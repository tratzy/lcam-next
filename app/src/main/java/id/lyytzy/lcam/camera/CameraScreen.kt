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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import id.lyytzy.lcam.processing.ProcessingQueue
import java.io.File
import java.util.concurrent.Executors

private val LcamInk = Color(0xFF080B10)
private val LcamGlass = Color(0xC91A2027)
private val LcamAccent = Color(0xFFFFD54F)
private val LcamMuted = Color(0xFFB4BAC2)

private enum class CameraMode(val title: String, val icon: ImageVector) {
    VIDEO("VIDEO", Icons.Rounded.Videocam), PHOTO("FOTO", Icons.Rounded.CameraAlt), PORTRAIT("POTRET", Icons.Rounded.AutoAwesome)
}
private enum class CameraPanel { SETTINGS, LUT }

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val requiredPermissions = remember { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(Manifest.permission.CAMERA) }
    var hasPermission by remember { mutableStateOf(requiredPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) }
    var front by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(5f) }
    var isCapturing by remember { mutableStateOf(false) }
    var flashEnabled by remember { mutableStateOf(false) }
    var hdrUi by remember { mutableStateOf(false) }
    var ratio by remember { mutableStateOf("4:3") }
    var mode by remember { mutableStateOf(CameraMode.PHOTO) }
    var panel by remember { mutableStateOf<CameraPanel?>(null) }
    var exposure by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("KAMERA SIAP") }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        hasPermission = requiredPermissions.all { results[it] == true || ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
    val controller = remember(context) {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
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
    LaunchedEffect(front, hasPermission) {
        if (hasPermission) {
            controller.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching { controller.cameraInfo?.zoomState?.value?.let { maxZoom = it.maxZoomRatio.coerceAtLeast(1f); zoom = it.zoomRatio.coerceIn(1f, maxZoom) } }
        }
    }
    DisposableEffect(executor) { onDispose { executor.shutdown() } }

    BoxWithConstraints(Modifier.fillMaxSize().background(LcamInk)) {
        val compact = maxHeight < 740.dp
        if (hasPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { view -> PreviewView(view).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
            )
            CameraGradients()
            Row(
                Modifier.fillMaxWidth().align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = .13f), modifier = Modifier.size(38.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("L", color = LcamAccent, fontWeight = FontWeight.Black, fontSize = 20.sp) }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("LCAM", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 1.2.sp)
                        Text("COMPUTATIONAL CAMERA", color = Color.White.copy(alpha = .68f), fontSize = 8.sp, letterSpacing = 1.1.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TopPill(text = if (hdrUi) "HDR · UI" else "HDR", selected = hdrUi, onClick = { hdrUi = !hdrUi })
                    TopIconButton(icon = Icons.Rounded.Tune, label = "Pengaturan", selected = panel == CameraPanel.SETTINGS, onClick = { panel = if (panel == CameraPanel.SETTINGS) null else CameraPanel.SETTINGS })
                }
            }
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (compact) 62.dp else 76.dp)
                    .clip(RoundedCornerShape(28.dp)).background(LcamGlass).border(1.dp, Color.White.copy(alpha = .12f), RoundedCornerShape(28.dp)).padding(horizontal = 7.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TopIconButton(icon = if (flashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, label = "Flash", selected = flashEnabled, onClick = {
                    flashEnabled = !flashEnabled
                    controller.imageCaptureFlashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                })
                TopIconButton(icon = Icons.Rounded.HdrOn, label = "HDR", selected = hdrUi, onClick = { hdrUi = !hdrUi })
                TopPill(text = ratio, selected = false, onClick = { ratio = when (ratio) { "4:3" -> "16:9"; "16:9" -> "1:1"; else -> "4:3" } })
                TopIconButton(icon = Icons.Rounded.GridOn, label = "Grid", selected = false, onClick = { status = "KISI BANTU: PRATINJAU UI" })
                TopIconButton(icon = Icons.Rounded.Timer, label = "Timer", selected = false, onClick = { status = "TIMER: BELUM AKTIF" })
                TopPill(text = "LUT", selected = panel == CameraPanel.LUT, onClick = { panel = if (panel == CameraPanel.LUT) null else CameraPanel.LUT })
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp)
                    .padding(bottom = if (compact) 8.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(status, color = Color.White.copy(alpha = .84f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp)
                Spacer(Modifier.height(if (compact) 4.dp else 9.dp))
                ZoomSelector(zoom = zoom, maxZoom = maxZoom, onZoom = { zoom = it; controller.setZoomRatio(it) })
                Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundAction(icon = Icons.Rounded.Image, label = "Galeri", modifier = Modifier.size(52.dp), onClick = { status = "GALERI — SEGERA HADIR" })
                    ShutterButton(isCapturing = isCapturing, onClick = {
                        if (!isCapturing && mode == CameraMode.PHOTO) {
                            isCapturing = true
                            capture(context, controller, executor) { status = it.uppercase(); isCapturing = false }
                        } else if (mode != CameraMode.PHOTO) status = "MODE ${mode.title} — UI PRATINJAU"
                    })
                    RoundAction(icon = Icons.Rounded.Cameraswitch, label = "Balik kamera", modifier = Modifier.size(52.dp), onClick = { front = !front })
                }
                Spacer(Modifier.height(if (compact) 8.dp else 13.dp))
                ModeSelector(mode = mode, onSelect = { mode = it })
                Spacer(Modifier.height(if (compact) 7.dp else 11.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("AUTO", color = LcamAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("AI DENOISE · SETELAH CAPTURE", color = Color.White.copy(alpha = .64f), fontSize = 9.sp, letterSpacing = .65.sp)
                    Text("${if (zoom % 1f == 0f) zoom.toInt() else String.format("%.1f", zoom)}×", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            AnimatedVisibility(visible = panel != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                CameraControlSheet(
                    panel = panel ?: CameraPanel.SETTINGS,
                    compact = compact,
                    ratio = ratio,
                    hdrUi = hdrUi,
                    exposure = exposure,
                    onDismiss = { panel = null },
                    onRatio = { ratio = it },
                    onHdr = { hdrUi = !hdrUi },
                    onExposure = { exposure = it },
                    onLutOpen = { panel = CameraPanel.LUT },
                    onStatus = { status = it }
                )
            }
        } else {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = Color.White.copy(alpha = .08f), shape = CircleShape, modifier = Modifier.size(70.dp)) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.CameraAlt, null, tint = LcamAccent, modifier = Modifier.size(32.dp)) } }
                Text("Izin kamera diperlukan", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("LCAM menggunakan kamera untuk pratinjau dan mengambil foto.", color = LcamMuted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { permissionLauncher.launch(requiredPermissions) }, colors = ButtonDefaults.buttonColors(containerColor = LcamAccent, contentColor = LcamInk)) { Text("Izinkan kamera", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun CameraGradients() {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .46f), Color.Transparent, Color.Transparent, LcamInk.copy(alpha = .82f)))))
}

@Composable
private fun TopPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = if (selected) LcamAccent.copy(alpha = .17f) else Color.White.copy(alpha = .08f), modifier = Modifier.height(38.dp).border(1.dp, if (selected) LcamAccent.copy(alpha = .78f) else Color.White.copy(alpha = .13f), RoundedCornerShape(20.dp))) {
        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text(text, color = if (selected) LcamAccent else Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = .5.sp) }
    }
}

@Composable
private fun TopIconButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = if (selected) LcamAccent.copy(alpha = .16f) else Color.Transparent, modifier = Modifier.size(38.dp), contentColor = if (selected) LcamAccent else Color.White) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun ZoomSelector(zoom: Float, maxZoom: Float, onZoom: (Float) -> Unit) {
    val marks = listOf(1f, 2f, 3f).filter { it <= maxZoom + .01f }.ifEmpty { listOf(1f) }
    Row(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .34f)).border(1.dp, Color.White.copy(alpha = .12f), CircleShape).padding(horizontal = 7.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        marks.forEach { factor ->
            val chosen = kotlin.math.abs(zoom - factor) < .08f
            Surface(onClick = { onZoom(factor) }, shape = CircleShape, color = if (chosen) Color.White.copy(alpha = .17f) else Color.Transparent, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) { Text("${factor.toInt()}×", color = if (chosen) LcamAccent else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
        }
        if (maxZoom > 3.15f) {
            IconButton(onClick = { onZoom(if (zoom < 3.9f) 4f.coerceAtMost(maxZoom) else 1f) }, modifier = Modifier.size(38.dp)) {
                Text("${if (zoom >= 3.9f) "4" else "＋"}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ShutterButton(isCapturing: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = !isCapturing, shape = CircleShape, color = Color.White.copy(alpha = .2f), modifier = Modifier.size(78.dp).border(1.5.dp, Color.White.copy(alpha = .82f), CircleShape), contentColor = LcamInk) {
        Box(contentAlignment = Alignment.Center) { Surface(shape = CircleShape, color = if (isCapturing) LcamAccent else Color.White, modifier = Modifier.size(62.dp)) {} }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.Black.copy(alpha = .32f), modifier = modifier.border(1.dp, Color.White.copy(alpha = .34f), CircleShape), contentColor = Color.White) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp)) }
    }
}

@Composable
private fun ModeSelector(mode: CameraMode, onSelect: (CameraMode) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.Black.copy(alpha = .52f)).border(1.dp, Color.White.copy(alpha = .18f), CircleShape).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        CameraMode.values().forEach { item ->
            val selected = item == mode
            Surface(onClick = { onSelect(item) }, shape = CircleShape, color = if (selected) Color.White.copy(alpha = .16f) else Color.Transparent, modifier = Modifier.weight(1f).height(42.dp), contentColor = if (selected) LcamAccent else Color.White) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize()) {
                    Icon(item.icon, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(item.title, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .35.sp)
                }
            }
        }
    }
}

@Composable
private fun CameraControlSheet(
    panel: CameraPanel,
    compact: Boolean,
    ratio: String,
    hdrUi: Boolean,
    exposure: Float,
    onDismiss: () -> Unit,
    onRatio: (String) -> Unit,
    onHdr: () -> Unit,
    onExposure: (Float) -> Unit,
    onLutOpen: () -> Unit,
    onStatus: (String) -> Unit
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f)).clickable(onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).navigationBarsPadding()
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 30.dp, bottomEnd = 30.dp))
                .background(Brush.verticalGradient(listOf(Color(0xF22B333C), Color(0xF20F1318))))
                .border(1.dp, Color.White.copy(alpha = .23f), RoundedCornerShape(30.dp))
                .padding(horizontal = 18.dp, vertical = if (compact) 13.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = onDismiss, shape = CircleShape, color = Color.White.copy(alpha = .10f), modifier = Modifier.size(38.dp)) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.KeyboardArrowDown, "Tutup panel", tint = Color.White) } }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (panel == CameraPanel.LUT) "LOOK & WARNA" else "KONTROL KAMERA", color = LcamMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Text(if (panel == CameraPanel.LUT) "Gaya gambar" else "Sesuaikan bingkai", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Surface(onClick = onDismiss, shape = CircleShape, color = Color.White.copy(alpha = .10f), modifier = Modifier.size(38.dp)) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, "Selesai", tint = LcamAccent) } }
            }
            HorizontalDivider(color = Color.White.copy(alpha = .12f))
            if (panel == CameraPanel.LUT) {
                Text("LUT", color = LcamAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.1.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(listOf("Natural", "Warm", "Cinematic", "Mono", "Log → Rec.709")) { name ->
                        Surface(onClick = { onStatus("LOOK $name · PRATINJAU UI, BELUM DITERAPKAN") }, shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = .08f), modifier = Modifier.width(104.dp).height(68.dp).border(1.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(16.dp))) {
                            Column(Modifier.fillMaxSize().padding(9.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                Box(Modifier.fillMaxWidth().height(24.dp).clip(RoundedCornerShape(9.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF334C5B), Color(0xFFBA8560), Color(0xFFE3C38A)))))
                                Text(name, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                Text("LUT belum memengaruhi hasil foto; ini baru panel desain.", color = LcamMuted, fontSize = 10.sp)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("FLASH" to Icons.Rounded.FlashOff, "HDR" to Icons.Rounded.HdrOn, "RASIO" to Icons.Rounded.CropFree, "LUT" to Icons.Rounded.AutoAwesome).forEachIndexed { index, (title, icon) ->
                        val active = when (index) { 1 -> hdrUi; else -> false }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
                            when (index) {
                                1 -> onHdr()
                                2 -> onRatio(when (ratio) { "4:3" -> "16:9"; "16:9" -> "1:1"; else -> "4:3" })
                                3 -> onLutOpen()
                                else -> onStatus("FLASH DIATUR DARI TOMBOL ATAS")
                            }
                        }) {
                            Surface(shape = CircleShape, color = if (active) LcamAccent.copy(alpha = .17f) else Color.White.copy(alpha = .07f), modifier = Modifier.size(if (compact) 48.dp else 56.dp).border(1.dp, if (active) LcamAccent.copy(alpha = .5f) else Color.White.copy(alpha = .18f), CircleShape)) {
                                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (active) LcamAccent else Color.White, modifier = Modifier.size(21.dp)) }
                            }
                            Spacer(Modifier.height(5.dp)); Text(title, color = if (active) LcamAccent else Color.White.copy(alpha = .88f), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = .4.sp)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("KOMPENSASI EV", color = LcamMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                        Text("${if (exposure > 0) "+" else ""}${String.format("%.1f", exposure)} EV · UI", color = LcamAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(value = exposure, onValueChange = onExposure, valueRange = -2f..2f, steps = 7, colors = SliderDefaults.colors(thumbColor = LcamAccent, activeTrackColor = LcamAccent, inactiveTrackColor = Color.White.copy(alpha = .25f)))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RASIO", color = LcamMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("4:3", "16:9", "1:1").forEach { item -> TopPill(item, ratio == item, onClick = { onRatio(item) }) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Grid · Timer · ISO · Shutter · WB", color = LcamMuted, fontSize = 9.sp)
                    Text("BELUM AKTIF", color = Color.White.copy(alpha = .48f), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp)
                }
            }
        }
    }
}

private fun capture(context: android.content.Context, controller: LifecycleCameraController, executor: java.util.concurrent.Executor, report: (String) -> Unit) {
    val stagingDir = File(context.filesDir, "originals").apply { mkdirs() }
    val temporary = File(stagingDir, "capture-${System.currentTimeMillis()}.jpg")
    controller.takePicture(ImageCapture.OutputFileOptions.Builder(temporary).build(), executor, object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
            try {
                val requestId = ProcessingQueue.enqueue(context, temporary)
                Handler(Looper.getMainLooper()).post { report("FOTO TERSIMPAN · AI DENOISE DIANTREKAN #${requestId.toString().take(8)}") }
            } catch (e: Exception) { Handler(Looper.getMainLooper()).post { report("FOTO ASLI TERSIMPAN · ANTREAN GAGAL: ${e.message ?: "ERROR"}") } }
        }
        override fun onError(exception: ImageCaptureException) {
            temporary.delete()
            Handler(Looper.getMainLooper()).post { report("CAPTURE GAGAL: ${exception.message ?: "KAMERA ERROR"}") }
        }
    })
}
