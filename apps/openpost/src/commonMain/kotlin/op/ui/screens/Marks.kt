package op.ui.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import op.LocalApp
import op.Route
import op.mark
import op.ui.kit.tap
import openpost.data.Notification

fun Modifier.opMark(key: String): Modifier = mark(key)

fun Modifier.opTap(onClick: () -> Unit): Modifier = tap(RoundedCornerShape(8.dp), onClick = onClick)

/** Where a notification leads, inside its own connection and project. */
fun noticeRoute(conn: String, n: Notification): Route {
    val publication = n.publicationId
    val task = n.taskId
    return when {
        n.kind.startsWith("task_") && task != null -> Route.Task(conn, n.projectId, task)
        publication != null -> Route.Pub(conn, n.projectId, publication, n.variantId)
        task != null -> Route.Task(conn, n.projectId, task)
        else -> Route.Home(conn, n.projectId)
    }
}
