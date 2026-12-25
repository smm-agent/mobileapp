@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package openpost.shell

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import openpost.data.SessionStore

/**
 * OpenPost in a browser tab. `?link=openpost://app/…` or `?link=https://…` stands in for a tapped link; it is taken off the address
 * once read, so a reload comes back to where the person was rather than to the link.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val host = OpenPostHost(CoroutineScope(SupervisorJob() + Dispatchers.Main), WebSessionStore(), "Браузер", "web", debug = true)
    queryParam("link")?.let {
        host.deliver(it)
        dropQuery()
    }
    ComposeViewport(viewportContainerId = "composeTarget") { OpenPostShell(host) }
}

private fun queryParam(name: String): String? = searchString().removePrefix("?").split('&')
    .firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.let { decodeURIComponent(it) }

private fun searchString(): String = js("window.location.search")

private fun dropQuery(): Unit = js("history.replaceState(history.state, '', window.location.pathname)")

private external fun decodeURIComponent(value: String): String

/**
 * The connections and tokens in `localStorage`. A token there is readable by any script of this origin: the web
 * build is for trying OpenPost and for the walk-throughs, not a device to keep signed in.
 */
class WebSessionStore : SessionStore {
    override fun loadConnections(): String? = get("openpost:connections")
    override fun saveConnections(json: String) = put("openpost:connections", json)
    override suspend fun saveToken(connId: String, token: String) = put("openpost:token:$connId", token)
    override suspend fun readToken(connId: String): String? = get("openpost:token:$connId")
    override suspend fun deleteToken(connId: String) = remove("openpost:token:$connId")
}

private fun get(key: String): String? = js("window.localStorage.getItem(key)")
private fun put(key: String, value: String): Unit = js("{ window.localStorage.setItem(key, value); }")
private fun remove(key: String): Unit = js("{ window.localStorage.removeItem(key); }")
