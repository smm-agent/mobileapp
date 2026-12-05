package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Scissors
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.Field
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import kotlinx.coroutines.launch
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.rememberLoad
import op.ui.kit.Panel
import op.ui.kit.formatLabel
import op.ui.kit.Nets
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.Screen
import op.ui.parts.StatusPill
import op.ui.parts.Thumb
import op.ui.parts.Top
import openpost.data.publication
import openpost.data.reviewQueue

/** 02 — the project's home (the full one comes with the review stage). */
@Composable
fun HomeScreen(conn: String, project: String) {
    val app = LocalApp.current
    val store = LocalStore.current
    val p = store.project(conn, project)
    Screen {
        Top(p?.name ?: tr("Проект"), store.connection(conn)?.title)
        if (p != null) Panel(onClick = { app.go(Route.Review(conn, project)) }) {
            Text(tr("Ждут согласования"), variant = TextVariant.Muted)
            Text(p.counters.pendingReview.toString(), Modifier.mark("home:waiting"), variant = TextVariant.H2)
        }
    }
}

/** Sign in to a server with a password (the QR comes with its own stage). */
@Composable
fun ConnectScreen(r: Route.Connect) {
    val app = LocalApp.current
    val store = LocalStore.current
    var server by remember { mutableStateOf("http://localhost:17280") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Screen {
        Top(tr("Подключение к серверу"), tr("Адрес сервера OpenPost и ваш вход"))
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr("Сервер")) { Input(server, { server = it }, Modifier.fillMaxWidth().mark("connect:server")) }
                Field(tr("Почта")) { Input(email, { email = it }, Modifier.fillMaxWidth().mark("connect:email"), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)) }
                Field(tr("Пароль")) { Input(password, { password = it }, Modifier.fillMaxWidth().mark("connect:password"), password = true) }
                error?.let { Text(it, variant = TextVariant.Small, color = cx.m42.superizer.kit.Kit.colors.destructive) }
                Button(
                    tr("Войти"),
                    onClick = {
                        busy = true
                        error = null
                        // The app's scope: this screen goes away the moment the connection is added.
                        val first = store.session.connections.value.isEmpty()
                        store.scope.launch {
                            store.session.login(server, email, password)
                                .onSuccess { c ->
                                    store.refreshProjects()
                                    val project = store.projects[c.id]?.firstOrNull()
                                    val to = if (project != null) Route.Home(c.id, project.id) else Route.Projects()
                                    if (first) app.reset(to) else app.go(to)
                                }
                                .onFailure { error = it.message }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().mark("connect:login"),
                    loading = busy,
                )
            }
        }
    }
}
