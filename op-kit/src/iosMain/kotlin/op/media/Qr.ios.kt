@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSSelectorFromString
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIViewController
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** The camera reading one QR code; null where there is no camera, as on the simulator. */
@Composable
actual fun rememberQrScanner(onText: (String) -> Unit): (() -> Unit)? {
    val read = rememberUpdatedState(onText)
    if (AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) == null) return null
    return {
        // iOS asks the person the first time; a refusal is final until they change it in Settings.
        AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
            if (granted) dispatch_async(dispatch_get_main_queue()) {
                val scanner = ScannerController { read.value(it) }
                scanner.modalPresentationStyle = UIModalPresentationFullScreen
                topController()?.presentViewController(scanner, animated = true, completion = null)
            }
        }
    }
}

private class ScannerController(private val onText: (String) -> Unit) : UIViewController(nibName = null, bundle = null) {
    private val session = AVCaptureSession()
    private val preview = AVCaptureVideoPreviewLayer(session = session)
    private val close = UIButton.buttonWithType(UIButtonTypeSystem)
    private var done = false

    // The output keeps its delegate weakly, so it is held here.
    private val reader = object : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
            val text = (didOutputMetadataObjects.firstOrNull() as? AVMetadataMachineReadableCodeObject)?.stringValue ?: return
            if (done) return
            done = true
            dismissViewControllerAnimated(true) { onText(text) }
        }
    }

    override fun viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.blackColor
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) ?: return
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, error = null) ?: return
        if (session.canAddInput(input)) session.addInput(input)
        val output = AVCaptureMetadataOutput()
        if (session.canAddOutput(output)) {
            session.addOutput(output)
            output.setMetadataObjectsDelegate(reader, queue = dispatch_get_main_queue())
            // Only after the output joined the session: before that it knows no types.
            output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        }
        preview.videoGravity = AVLayerVideoGravityResizeAspectFill
        view.layer.addSublayer(preview)
        close.setTitle("×", forState = UIControlStateNormal)
        close.titleLabel?.font = platform.UIKit.UIFont.systemFontOfSize(40.0)
        close.tintColor = UIColor.whiteColor
        close.setFrame(CGRectMake(12.0, 48.0, 56.0, 56.0))
        close.addTarget(this, action = NSSelectorFromString("closeTapped"), forControlEvents = UIControlEventTouchUpInside)
        view.addSubview(close)
        // startRunning blocks while the camera comes up.
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.startRunning() }
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        preview.setFrame(view.bounds)
    }

    override fun viewDidDisappear(animated: Boolean) {
        super.viewDidDisappear(animated)
        session.stopRunning()
    }

    @ObjCAction
    fun closeTapped() {
        dismissViewControllerAnimated(true, completion = null)
    }
}
