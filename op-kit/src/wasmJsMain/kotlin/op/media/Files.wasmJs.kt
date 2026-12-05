@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package op.media

import androidx.compose.runtime.Composable
import kotlin.io.encoding.Base64

@Composable
actual fun rememberFilePicker(maxBytes: Long, onTooBig: (String) -> Unit, onPicked: (PickedFile) -> Unit): () -> Unit = {
    pickFile(maxBytes.toDouble(), onTooBig) { name, type, base64 -> onPicked(PickedFile(name, type, Base64.decode(base64))) }
}

private fun pickFile(max: Double, tooBig: (String) -> Unit, done: (String, String, String) -> Unit): Unit = js(
    """{
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = 'image/*,video/*';
        input.onchange = () => {
            const file = input.files && input.files[0];
            if (!file) return;
            if (file.size > max) { tooBig(file.name); return; }
            const reader = new FileReader();
            reader.onload = () => done(file.name, file.type || 'application/octet-stream', String(reader.result).split(',')[1] || '');
            reader.readAsDataURL(file);
        };
        input.click();
    }""",
)
