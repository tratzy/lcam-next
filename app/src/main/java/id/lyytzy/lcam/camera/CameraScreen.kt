package id.lyytzy.lcam.camera

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import id.lyytzy.lcam.processing.ProcessingQueue
import java.io.File
import java.util.concurrent.Executors

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else arrayOf(Manifest.permission.CAMERA)
    }
    var hasPermission by remember { mutableStateOf(requiredPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) }
    var front by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var isCapturing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Capture kualitas maksimum • denoise AI lokal") }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        hasPermission = requiredPermissions.all { results[it] == true || ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
    val controller = remember(context) {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            setImageCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            setImageCaptureResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY).build())
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    LaunchedEffect(hasPermission) { if (!hasPermission) permissionLauncher.launch(requiredPermissions) }
    DisposableEffect(controller, lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        controller.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        onDispose { controller.unbind() }
    }
    LaunchedEffect(front, hasPermission) { if (hasPermission) controller.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA }
    DisposableEffect(controller) {
        controller.setImageAnalysisAnalyzer(executor) { image -> image.close() }
        onDispose { controller.clearImageAnalysisAnalyzer(); executor.shutdown() }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF070B10))) {
        if (hasPermission) {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { view -> PreviewView(view).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER } })
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("LCAM  •  AUTO", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Surface(color = Color.Black.copy(alpha = .42f), shape = RoundedCornerShape(30.dp)) { Text("●  ORIGINAL → PROSES", Modifier.padding(horizontal = 14.dp, vertical = 9.dp), color = Color.White) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(message, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Slider(value = zoom, onValueChange = { zoom = it; controller.setZoomRatio(it) }, valueRange = 1f..5f)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { front = !front }) { Text("Balik") }
                        Surface(onClick = { if (!isCapturing) { isCapturing = true; capture(context, controller, executor) { message = it; isCapturing = false } } }, shape = CircleShape, color = Color.White.copy(alpha = .9f), modifier = Modifier.size(76.dp)) {
                            Box(contentAlignment = Alignment.Center) { Surface(shape = CircleShape, color = if (isCapturing) Color(0xFF52616F) else Color(0xFF18222C), modifier = Modifier.size(60.dp)) {} }
                        }
                        TextButton(onClick = { controller.imageCaptureFlashMode = if (controller.imageCaptureFlashMode == ImageCapture.FLASH_MODE_ON) ImageCapture.FLASH_MODE_OFF else ImageCapture.FLASH_MODE_ON }) { Text(if (controller.imageCaptureFlashMode == ImageCapture.FLASH_MODE_ON) "Flash ON" else "Flash OFF") }
                    }
                }
            }
        } else Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Izin kamera diperlukan untuk mengambil foto.", color = Color.White)
            Button(onClick = { permissionLauncher.launch(requiredPermissions) }) { Text("Izinkan kamera") }
        }
    }
}

private fun capture(context: android.content.Context, controller: LifecycleCameraController, executor: java.util.concurrent.Executor, report: (String) -> Unit) {
    val stagingDir = File(context.filesDir, "originals").apply { mkdirs() }
    val temporary = File(stagingDir, "capture-${System.currentTimeMillis()}.jpg")
    controller.takePicture(ImageCapture.OutputFileOptions.Builder(temporary).build(), executor, object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
            try {
                val length = temporary.length()
                val requestId = ProcessingQueue.enqueue(context, temporary)
                Handler(Looper.getMainLooper()).post { report("Capture ${length / 1024} KB • AI queue #${requestId.toString().take(8)}") }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post { report("Original tersimpan; antrean AI gagal: ${e.message ?: "error"}") }
            }
        }
        override fun onError(exception: ImageCaptureException) {
            temporary.delete()
            Handler(Looper.getMainLooper()).post { report("Pengambilan foto gagal: ${exception.message ?: "error kamera"}") }
        }
    })
}
