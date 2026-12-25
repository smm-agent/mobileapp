package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Upload
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import kotlinx.coroutines.launch
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.media.PlayerController
import op.media.VideoSurface
import op.media.rememberFilePicker
import op.media.rememberLinkSharer
import op.rememberLoad
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.ConfirmDialog
import op.ui.kit.Dialog
import op.ui.kit.EmptyState
import op.ui.kit.Grid
import op.ui.kit.RemoteImage
import op.ui.kit.byWindow
import op.ui.kit.tap
import op.ui.kit.whenText
import op.ui.parts.ChipRow
import op.ui.parts.Screen
import op.ui.parts.Top
import openpost.data.Media
import openpost.data.deleteMedia
import openpost.data.media
import openpost.data.mediaItem
import openpost.data.uploadMedia

private const val MAX_UPLOAD = 100L * 1024 * 1024

private fun sizeText(bytes: Long): String = if (bytes >= 1024 * 1024) tr("{0} МБ", (bytes * 10 / 1024 / 1024) / 10.0) else tr("{0} КБ", (bytes / 1024).coerceAtLeast(1))

private fun duration(m: Media): String? = m.av?.durationSec?.let { "${it.toInt() / 60}:${(it.toInt() % 60).toString().padStart(2, '0')}" }

/** 18 — the library: a grid of pictures and videos, a filter by kind, upload; a file opens by its own link. */
@Composable
fun MediaScreen(r: Route.Media) {
    if (r.view == "picture" && r.item != null) {
        MediaPicture(r, r.item)
        return
    }
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project, r.f) { store.client.media(r.conn, r.project, r.f) }
    var uploading by remember { mutableStateOf<String?>(null) }
    val pick = rememberFilePicker(MAX_UPLOAD, { app.toast(tr("Файл слишком большой"), it, "danger") }) { file ->
        uploading = file.name
        store.scope.launch {
            store.client.uploadMedia(r.conn, r.project, file.name, file.mimeType, file.bytes)
                .onSuccess { store.changed(); app.toast(tr("Загружено"), it.name) }
                .onFailure { app.toasts.error(it) }
            uploading = null
        }
    }
    Screen {
        Top(tr("Медиа"), l.value?.let { tr("файлов: {0}", it.total) }, back = true) {
            Button(tr("Загрузить"), onClick = pick, size = ButtonSize.Sm, leadingIcon = Lucide.Upload, loading = uploading != null, modifier = Modifier.mark("upload"))
        }
        ChipRow {
            listOf(null to tr("Все"), "image" to tr("Картинки"), "video" to tr("Видео")).forEach { (k, label) -> Chip(label, r.f == k, { app.go(r.copy(f = k, item = null)) }, Modifier.mark("f:${k ?: "all"}")) }
        }
        uploading?.let { Text(tr("Загружается {0}…", it), style = Type.caption, color = Kit.colors.mutedForeground) }
        Loads(l) { page ->
            if (page.items.isEmpty()) EmptyState(Lucide.Image, tr("Файлов нет"), tr("Загрузите картинку или видео"))
            else Grid(columns = byWindow(3, 4, 6), gap = 8.dp) {
                page.items.forEach { m ->
                    Column(Modifier.mark("media:${m.id}").opTap { app.go(r.copy(item = m.id)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Kit.colors.muted), contentAlignment = Alignment.BottomEnd) {
                            RemoteImage(r.conn, if (m.isImage) m.url else m.previewUrl?.takeIf { !m.isVideo }, Modifier.fillMaxSize())
                            if (m.isVideo) {
                                Box(Modifier.align(Alignment.Center).size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { Icon(Lucide.Play, null, size = 15.dp, tint = Color.White) }
                                duration(m)?.let { Text(it, Modifier.padding(4.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp), style = Type.caption, color = Color.White) }
                            }
                        }
                        Text(m.name, style = Type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    val listed = l.value?.items?.firstOrNull { it.id == r.item }
    var fetched by remember(r.conn, r.item) { mutableStateOf<Media?>(null) }
    LaunchedEffect(r.conn, r.item, l.value, listed) {
        val id = r.item
        if (id != null && l.value != null && listed == null) {
            store.client.mediaItem(r.conn, id).onSuccess { fetched = it }
        } else if (id == null || listed != null) {
            fetched = null
        }
    }
    (listed ?: fetched?.takeIf { it.id == r.item })?.let { m -> MediaView(r, m) }
}

/** The open file's picture on the whole screen. */
@Composable
private fun MediaPicture(r: Route.Media, id: String) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val l = rememberLoad(r.conn, id) { store.client.mediaItem(r.conn, id) }
    val m = l.value
    if (m == null) {
        Screen { Top(tr("Медиа"), back = true); Loads(l) {} }
        return
    }
    // A video has its own player in the file's card.
    LaunchedEffect(m.isImage) { if (!m.isImage) app.replace(r.copy(view = null)) }
    PictureViewer(
        r.conn, listOf(m).filter { it.isImage }, m.id,
        onPage = {},
        onClose = { app.back() },
        onShare = { share(shareLink(store, r.copy(view = null)), it.name) },
    )
}

@Composable
private fun MediaView(r: Route.Media, m: Media) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    var confirm by remember { mutableStateOf(false) }
    Dialog({ app.go(r.copy(item = null)) }, m.name, listOfNotNull(sizeText(m.size), duration(m), whenText(m.createdAt)).joinToString(" · ")) {
        if (m.isVideo) {
            var url by remember(m.id) { mutableStateOf<String?>(null) }
            val player = remember(m.id) { PlayerController() }
            val playing by player.playing.collectAsState()
            LaunchedEffect(m.id) { store.client.mediaUrl(r.conn, m.id).onSuccess { url = it }.onFailure { app.toasts.error(it) } }
            VideoSurface(url, player, Modifier.fillMaxWidth().height(320.dp).mark("media-video"))
            Button(if (playing) tr("Пауза") else tr("Пуск"), onClick = { player.toggle() }, variant = ButtonVariant.Outline, leadingIcon = if (playing) Lucide.Pause else Lucide.Play, modifier = Modifier.mark("media-play"))
        } else RemoteImage(r.conn, m.url, Modifier.fillMaxWidth().height(320.dp).mark("media-picture").tap(hover = false) { app.go(r.copy(item = m.id, view = "picture")) }, ContentScale.Fit)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(tr("Поделиться"), onClick = { share(shareLink(store, r.copy(item = m.id)), m.name) }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.Share2, modifier = Modifier.mark("media-share"))
            Button(tr("Удалить"), onClick = { confirm = true }, variant = ButtonVariant.Destructive, size = ButtonSize.Sm, modifier = Modifier.mark("media-delete"))
        }
    }
    if (confirm) ConfirmDialog(
        onDismiss = { confirm = false }, title = tr("Удалить файл?"), text = tr("Файл исчезнет из медиатеки: {0}", m.name), confirm = tr("Удалить"), destructive = true,
        onConfirm = {
            confirm = false
            store.scope.launch { store.client.deleteMedia(r.conn, m.id).onSuccess { app.go(r.copy(item = null)); store.changed(); app.toast(tr("Файл удалён")) }.onFailure { app.toasts.error(it) } }
        },
    )
}
