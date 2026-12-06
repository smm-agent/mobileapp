@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCompatible
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

/**
 * The system's photo picker: it needs no access to the library, the app gets only what the person chose.
 * "Compatible" hands over JPEG and H.264 rather than HEIC and HEVC, which the server and browsers may not read.
 */
@Composable
actual fun rememberFilePicker(maxBytes: Long, onTooBig: (String) -> Unit, onPicked: (PickedFile) -> Unit): () -> Unit {
    val tooBig = rememberUpdatedState(onTooBig)
    val picked = rememberUpdatedState(onPicked)
    // Held here: the picker keeps its delegate weakly.
    val delegate = remember(maxBytes) { PickerDelegate(maxBytes, { tooBig.value(it) }, { picked.value(it) }) }
    return {
        val configuration = PHPickerConfiguration().apply {
            selectionLimit = 1
            filter = PHPickerFilter.anyFilterMatchingSubfilters(listOf(PHPickerFilter.imagesFilter(), PHPickerFilter.videosFilter()))
            preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCompatible
        }
        val picker = PHPickerViewController(configuration)
        picker.delegate = delegate
        topController()?.presentViewController(picker, animated = true, completion = null)
    }
}

private class PickerDelegate(
    private val maxBytes: Long,
    private val onTooBig: (String) -> Unit,
    private val onPicked: (PickedFile) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val provider = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider ?: return
        val type = provider.registeredTypeIdentifiers.firstOrNull() as? String ?: return
        provider.loadFileRepresentationForTypeIdentifier(type) { url, _ ->
            // The file is only there until this block returns, so it is read here.
            val data = url?.let { NSData.dataWithContentsOfURL(it) } ?: return@loadFileRepresentationForTypeIdentifier
            val extension = url.pathExtension.orEmpty()
            val name = (provider.suggestedName ?: "file") + if (extension.isEmpty()) "" else ".$extension"
            val bytes = if (data.length.toLong() > maxBytes) null else data.toByteArray()
            val mime = UTType.typeWithIdentifier(type)?.preferredMIMEType ?: "application/octet-stream"
            dispatch_async(dispatch_get_main_queue()) {
                if (bytes == null) onTooBig(name) else onPicked(PickedFile(name, mime, bytes))
            }
        }
    }
}

private fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
