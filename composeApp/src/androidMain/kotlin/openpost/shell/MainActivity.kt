package openpost.shell

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.fragment.app.FragmentActivity
import app.openpost.BuildConfig
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import cx.m42.superizer.host.platform.AndroidHost
import cx.m42.superizer.host.push.PushTransport
import cx.m42.superizer.host.storage.initPrefs
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import openpost.data.SessionStore
import openpost.shell.update.SelfUpdate
import openpost.shell.update.createSelfUpdate

/** OpenPost on Android: one activity drawing the shell; links arrive as intents. */
@OptIn(ExperimentalComposeUiApi::class)
// A FragmentActivity: the shell's lock is the system's BiometricPrompt, which can only be shown from one.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        initPrefs(this)
        AndroidHost.init(this)
        op.media.initLinkPlatform(this)
        createChannels()
        val host = Holder.host(applicationContext)
        val updates = Holder.updates(applicationContext)
        deliver(intent)
        // Test tags as resource ids, so a walk on a device finds elements (`adb shell uiautomator dump`).
        setContent {
            Box(Modifier.semantics { testTagsAsResourceId = true }) {
                OpenPostShell(host, overlay = updates?.let { update -> { langTag -> update.Overlay(langTag) } })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The `github` build: the periodic look at GitHub Releases, and the return from «install unknown apps».
        Holder.updates(applicationContext)?.onForeground()
    }

    /** The answer to the notification question: without it the host waits for ever and never asks or opens Settings again. */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        PushTransport.onPermissionResult(requestCode, grantResults)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deliver(intent)
    }

    private fun deliver(intent: Intent?) {
        intent?.data?.toString()?.let { Holder.host(applicationContext).deliver(it) }
        // A tap on a push the system drew: FCM hands the message's data over as the launch intent's extras.
        intent?.extras?.let { extras ->
            val data = extras.keySet().mapNotNull { key -> extras.getString(key)?.let { key to it } }.toMap()
            if (data["schemaVersion"] != null) PushTransport.deliverTap(data)
        }
    }

    /**
     * The channels the server's pushes name (`android.notification.channelId`, layers/app-openpost-mobile-api/lib/push):
     * one per kind of event, so the phone's settings can mute what is noise to this person. «Согласования» is also the
     * manifest's default. Created at every start: idempotent, and the way a name is corrected once the language is known
     * (the importance a person changed stays theirs — Android ignores it for an existing channel).
     */
    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val ru = java.util.Locale.getDefault().language == "ru"
        val high = NotificationManager.IMPORTANCE_HIGH
        val quiet = NotificationManager.IMPORTANCE_DEFAULT
        val channels = listOf(
            Channel(APPROVALS_CHANNEL, high, "Согласования" to "Approvals", "Публикации, которые ждут вашего согласования" to "Publications waiting for your approval"),
            Channel(QUESTIONS_CHANNEL, high, "Вопросы агента" to "Agent's questions", "Агент спросил и ждёт ответа" to "The agent asked and waits for an answer"),
            Channel(ERRORS_CHANNEL, high, "Ошибки" to "Errors", "Публикация не удалась, задание не выполнено" to "A publication or a task failed"),
            Channel(PUBLISHED_CHANNEL, quiet, "Опубликовано" to "Published", "Публикация вышла, задание агента выполнено" to "A publication is out, an agent's task is done"),
            Channel(FEEDBACK_CHANNEL, quiet, "Отзывы и комментарии" to "Feedback", "Агент нашёл новые комментарии и отзывы" to "The agent found new comments and reviews"),
        )
        val manager = getSystemService(NotificationManager::class.java) ?: return
        for (c in channels) {
            manager.createNotificationChannel(
                NotificationChannel(c.id, if (ru) c.name.first else c.name.second, c.importance).apply {
                    description = if (ru) c.description.first else c.description.second
                },
            )
        }
    }

    private class Channel(val id: String, val importance: Int, val name: Pair<String, String>, val description: Pair<String, String>)

    private companion object {
        /** Must match the server's channel ids; «Согласования» is the manifest's default channel too. */
        const val APPROVALS_CHANNEL = "openpost-approvals"
        const val QUESTIONS_CHANNEL = "openpost-questions"
        const val ERRORS_CHANNEL = "openpost-errors"
        const val PUBLISHED_CHANNEL = "openpost-published"
        const val FEEDBACK_CHANNEL = "openpost-feedback"
    }

    /** One host per process, not per activity: a rotation must not rebuild every app. */
    private object Holder {
        private var host: OpenPostHost? = null
        private var updates: SelfUpdate? = null
        private var updatesMade = false

        /** Null outside the `github` build type. */
        fun updates(app: Context): SelfUpdate? {
            if (!updatesMade) { updates = createSelfUpdate(app); updatesMade = true }
            return updates
        }

        fun host(app: Context): OpenPostHost = host ?: OpenPostHost(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            AndroidSessionStore(app),
            "Android · " + Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL,
            "android",
            debug = BuildConfig.DEBUG,
            platformSections = listOfNotNull(updates(app)?.section),
        ).also { host = it }
    }
}

/**
 * The connections in the app's private preferences; each token sealed with an AES key that lives in the
 * Android Keystore and never leaves it. Not in backups (`allowBackup=false`).
 */
class AndroidSessionStore(context: Context) : SessionStore {
    private val prefs = context.getSharedPreferences("openpost.session", Context.MODE_PRIVATE)

    override fun loadConnections(): String? = prefs.getString("connections", null)
    override fun saveConnections(json: String) { prefs.edit().putString("connections", json).apply() }

    override suspend fun saveToken(connId: String, token: String) {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(token.encodeToByteArray())
        prefs.edit().putString("token.$connId", Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    override suspend fun readToken(connId: String): String? {
        val raw = prefs.getString("token.$connId", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(raw, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12)) }
            cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
        }.getOrNull()
    }

    override suspend fun deleteToken(connId: String) { prefs.edit().remove("token.$connId").apply() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val ALIAS = "openpost.tokens"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
