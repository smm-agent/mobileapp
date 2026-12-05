package op.media

import androidx.compose.runtime.Composable

/** The JVM build exists for tests only: nothing to pick. */
@Composable
actual fun rememberFilePicker(maxBytes: Long, onTooBig: (String) -> Unit, onPicked: (PickedFile) -> Unit): () -> Unit = {}
