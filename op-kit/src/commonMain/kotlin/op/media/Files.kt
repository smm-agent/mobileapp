package op.media

import androidx.compose.runtime.Composable

/** A file the person picked: its name, type and bytes. */
class PickedFile(val name: String, val mimeType: String, val bytes: ByteArray)

/**
 * The platform's file picker for pictures and videos. Returns a function that opens it; [onPicked] gets the file,
 * [onTooBig] its name when it is over [maxBytes] (read whole into memory, so there is a limit).
 */
@Composable
expect fun rememberFilePicker(maxBytes: Long, onTooBig: (String) -> Unit, onPicked: (PickedFile) -> Unit): () -> Unit
