package my.ourtech.route

import androidx.compose.ui.res.stringResource

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executor

class WireGuardQrScannerActivity : ComponentActivity() {
    private var cameraView: WireGuardCameraPreview? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            finishWithError(getString(R.string.qr_no_camera))
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            finishWithError(getString(R.string.qr_permission_required))
            return
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF9CB5FF), background = Color(0xFF090D16), surface = Color(0xFF151C2B)
            )) {
                ScannerScreen(
                    onPreview = { cameraView = it },
                    onDecoded = { config ->
                        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_CONFIGURATION, config))
                        finish()
                    },
                    onError = { finishWithError(it) },
                    onCancel = { setResult(Activity.RESULT_CANCELED); finish() }
                )
            }
        }
    }

    override fun onResume() { super.onResume(); cameraView?.resumeCamera() }
    override fun onPause() { cameraView?.pauseCamera(); super.onPause() }

    private fun finishWithError(value: String) {
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_ERROR, value))
        finish()
    }

    companion object {
        const val EXTRA_CONFIGURATION = "my.ourtech.route.extra.WIREGUARD_CONFIGURATION"
        const val EXTRA_ERROR = "my.ourtech.route.extra.SCAN_ERROR"
    }
}

@Composable
private fun ScannerScreen(
    onPreview: (WireGuardCameraPreview) -> Unit,
    onDecoded: (String) -> Unit,
    onError: (String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val pointCameraText = stringResource(R.string.qr_point_camera)
    val status = remember(pointCameraText) { mutableStateOf(pointCameraText) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = {
                WireGuardCameraPreview(context, onDecoded, { status.value = it }, onError).also(onPreview)
            },
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .background(Color(0xCC090D16))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.ui_scan_wireguard_qr_code_1dabab2f), style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(status.value, color = Color(0xFFD0D9EF))
            Button(onClick = onCancel, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) }
        }
    }
}

@SuppressLint("ViewConstructor")
private class WireGuardCameraPreview(
    context: Context,
    private val onDecoded: (String) -> Unit,
    private val onStatus: (String) -> Unit,
    private val onError: (String) -> Unit
) : SurfaceView(context), SurfaceHolder.Callback {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val worker = HandlerThread("ourroute-qr-camera").apply { start() }
    private val handler = Handler(worker.looper)
    private val decoding = AtomicBoolean(false)
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    @Volatile private var paused = false
    @Volatile private var closed = false

    init { holder.addCallback(this); setBackgroundColor(AndroidColor.BLACK) }

    override fun surfaceCreated(holder: SurfaceHolder) { if (!paused) openCamera() }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (!paused && device != null) startPreview(holder.surface)
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { closeCamera() }

    fun pauseCamera() { paused = true; closeCamera() }
    fun resumeCamera() {
        if (closed) return
        paused = false
        if (holder.surface.isValid && device == null) openCamera()
    }

    private fun openCamera() {
        if (closed || paused || device != null) return
        try {
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
            if (cameraId == null) { onError(context.getString(R.string.qr_no_usable_camera)); return }
            val characteristics = manager.getCameraCharacteristics(cameraId)
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val size = map?.getOutputSizes(android.graphics.ImageFormat.YUV_420_888)
                ?.filter { it.width in 320..1920 && it.height in 240..1440 }
                ?.minByOrNull { kotlin.math.abs(it.width * it.height - 1280 * 720) }
                ?: map?.getOutputSizes(android.graphics.ImageFormat.YUV_420_888)?.firstOrNull()
                ?: run { onError(context.getString(R.string.qr_no_frames)); return }
            reader = ImageReader.newInstance(size.width, size.height, android.graphics.ImageFormat.YUV_420_888, 2).also { imageReader ->
                imageReader.setOnImageAvailableListener({ source -> decodeFrame(source) }, handler)
            }
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (closed || paused) { camera.close(); return }
                    device = camera
                    onStatus(context.getString(R.string.qr_point_camera))
                    if (holder.surface.isValid) startPreview(holder.surface)
                }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close(); device = null
                    if (!paused && !closed) onError(context.getString(R.string.qr_camera_disconnected))
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close(); device = null
                    if (!paused && !closed) onError(context.getString(R.string.qr_camera_access_error))
                }
            }, handler)
        } catch (_: SecurityException) {
            onError(context.getString(R.string.qr_permission_unavailable))
        } catch (_: Exception) {
            onError(context.getString(R.string.qr_camera_start_error))
        }
    }

    private fun startPreview(surface: Surface) {
        val camera = device ?: return
        val imageSurface = reader?.surface ?: return
        try {
            val callback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(value: CameraCaptureSession) {
                    if (paused || closed) { value.close(); return }
                    session = value
                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surface)
                            addTarget(imageSurface)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        }.build()
                        value.setRepeatingRequest(request, null, handler)
                    } catch (_: Exception) { onError(context.getString(R.string.qr_preview_failed)) }
                }
                override fun onConfigureFailed(value: CameraCaptureSession) {
                    value.close()
                    onError(context.getString(R.string.qr_scan_failed))
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                camera.createCaptureSession(
                    SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR,
                        listOf(OutputConfiguration(surface), OutputConfiguration(imageSurface)),
                        Executor { command -> handler.post(command) },
                        callback
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(listOf(surface, imageSurface), callback, handler)
            }
        } catch (_: Exception) {
            onError(context.getString(R.string.qr_preview_failed))
        }
    }

    private fun decodeFrame(source: ImageReader) {
        val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return
        if (!decoding.compareAndSet(false, true)) { image.close(); return }
        try {
            val luma = image.lumaBytes()
            val result = QrProfileDecoder.decodeLuminance(luma, image.width, image.height)
            post { onDecoded(result) }
        } catch (_: IllegalArgumentException) {
            // No QR in this frame is normal while the user aims the camera.
        } catch (_: Exception) {
            // Camera frames are transient; do not log image or decoded content.
        } finally {
            image.close()
            decoding.set(false)
        }
    }

    private fun Image.lumaBytes(): ByteArray {
        val plane = planes.firstOrNull() ?: error("Camera frame has no luminance plane.")
        val buffer = plane.buffer.duplicate()
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val output = ByteArray(width * height)
        for (row in 0 until height) {
            val sourceOffset = row * rowStride
            val targetOffset = row * width
            if (pixelStride == 1) {
                buffer.position(sourceOffset)
                buffer.get(output, targetOffset, width)
            } else {
                for (column in 0 until width) output[targetOffset + column] = buffer.get(sourceOffset + column * pixelStride)
            }
        }
        return output
    }

    private fun closeCamera() {
        try { session?.close() } catch (_: Exception) {}
        session = null
        try { device?.close() } catch (_: Exception) {}
        device = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
    }

    override fun onDetachedFromWindow() {
        closed = true
        closeCamera()
        worker.quitSafely()
        super.onDetachedFromWindow()
    }

}
