package op.media

import androidx.compose.runtime.Composable

/** A function that opens the camera and reads one QR code, or null where there is no camera to scan with. */
@Composable
expect fun rememberQrScanner(onText: (String) -> Unit): (() -> Unit)?
