package op.media

import androidx.compose.runtime.Composable

@Composable
actual fun rememberQrScanner(onText: (String) -> Unit): (() -> Unit)? = null
