package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.CircleX
import com.composables.icons.lucide.FilePlus
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.TriangleAlert
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import op.i18n.tr
import op.theme.Type
import op.ui.kit.IconTile
import op.ui.kit.Panel
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.compact
import openpost.data.Notification

/** A tile of a summary: an icon, what is counted, the number; opens on a tap. */
@Composable
fun Tile(key: String, icon: ImageVector, tone: Tone, label: String, value: Int, onClick: () -> Unit) {
    Panel(Modifier.opMark("tile:$key"), onClick = onClick, gap = 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(icon, tone, size = if (compact) 40.dp else 46.dp)
            Column(Modifier.weight(1f)) {
                Text(label, style = Type.caption.copy(fontWeight = FontWeight.Medium), color = Kit.colors.mutedForeground, maxLines = 2)
                Text(value.toString(), style = Type.metric)
            }
        }
    }
}

/** What a notification says, with its icon. */
fun noticeIcon(kind: String): Pair<ImageVector, Tone> = when (kind) {
    "submitted" -> Lucide.FilePlus to Tone.Warn
    "publish_failed", "task_failed" -> Lucide.CircleX to Tone.Danger
    "task_error" -> Lucide.TriangleAlert to Tone.Danger
    "task_question" -> Lucide.MessageCircle to Tone.Brand
    "published", "manual_published" -> Lucide.CircleCheck to Tone.Success
    else -> Lucide.Send to Tone.Neutral
}

fun noticeTitle(n: Notification): String = when (n.kind) {
    "submitted" -> tr("Ждёт согласования: {0}", n.publicationName ?: "")
    "publish_failed" -> tr("Ошибка публикации: {0}", n.publicationName ?: "")
    "published" -> tr("Опубликовано: {0}", n.publicationName ?: "")
    "manual_published" -> tr("Опубликовано вручную: {0}", n.publicationName ?: "")
    "task_failed" -> tr("Задание не выполнено: {0}", n.taskTitle ?: "")
    "task_error" -> tr("Ошибка в задании: {0}", n.taskTitle ?: "")
    "task_question" -> tr("Вопрос агента: {0}", n.taskTitle ?: "")
    else -> n.publicationName ?: n.taskTitle ?: n.kind
}

/** Rows of notifications; [sub] says whose each is. */
@Composable
fun Notices(title: String?, items: List<Notification>, empty: String, sub: (Notification) -> String, unread: (Notification) -> Boolean = { false }, onOpen: (Notification) -> Unit) {
    Panel(title = title, flush = true) {
        if (items.isEmpty()) Text(empty, Modifier.padding(16.dp), style = Type.caption, color = Kit.colors.mutedForeground)
        items.forEachIndexed { i, n ->
            if (i > 0) RowLine(inset = 58.dp)
            val (icon, tone) = noticeIcon(n.kind)
            Row(
                Modifier.fillMaxWidth().opMark("notice:${n.id}").opTap { onOpen(n) }.padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(icon, tone, size = 30.dp)
                Column(Modifier.weight(1f)) {
                    Text(noticeTitle(n), style = Type.bodyMedium.copy(fontWeight = if (unread(n)) FontWeight.SemiBold else FontWeight.Normal), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(sub(n), style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
