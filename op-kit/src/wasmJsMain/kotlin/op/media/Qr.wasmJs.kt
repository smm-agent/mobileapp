package op.media

import androidx.compose.runtime.Composable

/** The browser build types the code or pastes the link. */
@Composable
actual fun rememberQrScanner(onText: (String) -> Unit): (() -> Unit)? = null
