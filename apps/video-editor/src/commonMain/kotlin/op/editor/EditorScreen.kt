package op.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.IconButton
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.i18n.I18n
import op.i18n.tr
import op.media.VideoSurface
import openpost.data.connectionFor
import openpost.data.variant

/** 10 — the dark editor. Stage 2: the video of the variant, play, seek and «Готово»; the edits come with stage 4. */
@Composable
internal fun EditorScreen(e: VideoEditorInstance) {
    val c = e.config
    val lang by e.runtime.locale.langTag.collectAsState()
    I18n.lang = if (lang.startsWith("en")) "en" else "ru"
    var conn by remember { mutableStateOf<String?>(null) }
    var url by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }

    LaunchedEffect(c.conn, c.net, c.v) {
        val found = e.client.connectionFor(c.conn, c.project)
        if (found == null) {
            problem = tr("Нет подключения с этим проектом")
            return@LaunchedEffect
        }
        conn = found
        e.client.variant(found, c.net).onSuccess { v ->
            title = v.publication?.name.orEmpty()
            val media = (v.revisions.firstOrNull { it.number == c.v }?.media ?: v.media).firstOrNull { it.isVideo }
            if (media == null) problem = tr("В варианте нет видео") else
                e.client.mediaUrl(found, media.id).onSuccess { url = it }.onFailure { problem = it.message }
        }.onFailure { problem = it.message }
    }

    val position by e.player.positionMs.collectAsState()
    val duration by e.player.durationMs.collectAsState()
    val playing by e.player.playing.collectAsState()
    val error by e.player.error.collectAsState()

    Column(Modifier.fillMaxSize().background(Color(0xFF0B0B0D)).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(tr("Закрыть"), onClick = { e.done(conn ?: c.conn) }, modifier = Modifier.testTag("video-editor:close")) { Icon(Lucide.X, null, tint = Color.White) }
            Text(title, Modifier.weight(1f), color = Color.White, maxLines = 1)
            Text(c.v?.let { tr("Версия {0}", it) } ?: tr("Последняя версия"), color = Color(0xFFB4B4BC))
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black), contentAlignment = Alignment.Center) {
            VideoSurface(url, e.player, Modifier.fillMaxSize().testTag("video-editor:video"))
            (problem ?: error)?.let { Text(it, color = Color(0xFFFF8A80)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(tr("Пуск"), onClick = { e.player.toggle() }, modifier = Modifier.testTag("video-editor:play")) { Icon(if (playing) Lucide.Pause else Lucide.Play, null, tint = Color.White) }
            Text(time(position) + " / " + time(duration), Modifier.testTag("video-editor:time"), color = Color.White, variant = TextVariant.Mono)
            SeekBar(
                value = if (duration > 0) position.toFloat() / duration else 0f,
                onSeek = { f -> if (duration > 0) e.player.seekTo((f * duration).toLong()) },
                modifier = Modifier.weight(1f).testTag("video-editor:seek"),
            )
        }
        // What the editor was opened with: the chain of ids a link carries.
        Text(
            "conn=${c.conn} project=${c.project} pub=${c.pub} net=${c.net} v=${c.v} t=${c.t} note=${c.note} view=${c.view}",
            Modifier.testTag("video-editor:config"), color = Color(0xFF8A8A93), variant = TextVariant.Small,
        )
        Button(tr("Готово"), onClick = { e.done(conn ?: c.conn) }, modifier = Modifier.fillMaxWidth().testTag("video-editor:done"), variant = ButtonVariant.Secondary)
    }
}

internal fun time(ms: Long): String {
    val s = ms / 1000
    return "${(s / 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}"
}

/** A thin bar of the video's length: a tap or a drag seeks there. */
@Composable
internal fun SeekBar(value: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { onSeek(it.x / size.width) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> onSeek((change.position.x / size.width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFF3A3A40)))
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(4.dp).background(Color.White))
    }
}
