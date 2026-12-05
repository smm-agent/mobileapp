package openpost.data

import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow

/**
 * `/graphql/live` of [conn]: one emission per `changes` event — «something of yours changed, ask again». Reconnects
 * after a break, slower each time; ends when the connection or its token is gone.
 */
// A channelFlow: ktor reads the stream in its own context, where a plain flow's `emit` is not allowed.
public fun OpClient.live(conn: String): Flow<Unit> = channelFlow {
    var pause = 2_000L
    var first = true
    while (true) {
        val server = serverOf(conn) ?: return@channelFlow
        val token = session.token(conn) ?: return@channelFlow
        var refused = false
        try {
            http.prepareGet("$server/graphql/live") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header(HttpHeaders.Accept, "text/event-stream")
                // A compressed stream arrives in blocks — the events would wait in the buffer.
                header(HttpHeaders.AcceptEncoding, "identity")
                timeout {
                    requestTimeoutMillis = Long.MAX_VALUE
                    socketTimeoutMillis = 90_000
                }
            }.execute { response ->
                if (response.status.value == 401) {
                    refused = true
                    return@execute
                }
                if (response.status.value != 200) return@execute
                pause = 2_000
                // Whatever happened while the stream was down is asked again.
                if (!first) send(Unit)
                first = false
                val channel = response.bodyAsChannel()
                var event = ""
                while (true) {
                    val line = channel.readUTF8Line() ?: break
                    when {
                        line.startsWith("event:") -> event = line.removePrefix("event:").trim()
                        line.startsWith("data:") && event == "changes" -> send(Unit)
                        line.isEmpty() -> event = ""
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        if (refused) {
            session.markSignedOut(conn)
            return@channelFlow
        }
        delay(pause)
        pause = (pause * 2).coerceAtMost(30_000)
    }
}
