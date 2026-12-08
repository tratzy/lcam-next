package id.lyytzy.lcam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import id.lyytzy.lcam.camera.CameraScreen

private enum class Destination { CAMERA, LIBRARY, SETTINGS }

@Composable
fun LcamApp() {
    var destination by remember { mutableStateOf(Destination.CAMERA) }
    Scaffold(containerColor = Color(0xFF090D13), bottomBar = {
        NavigationBar(containerColor = Color(0xEE121A24)) {
            listOf(Destination.CAMERA to "Kamera", Destination.LIBRARY to "Galeri", Destination.SETTINGS to "Pengaturan").forEach { (target, label) ->
                NavigationBarItem(selected = destination == target, onClick = { destination = target }, icon = { Text(when(target) { Destination.CAMERA -> "◉"; Destination.LIBRARY -> "▦"; Destination.SETTINGS -> "⚙" }) }, label = { Text(label) })
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (destination) {
                Destination.CAMERA -> CameraScreen()
                Destination.LIBRARY -> InfoScreen("Galeri LCAM", "Hasil foto yang selesai diproses akan tersimpan di Pictures/LCAM pada galeri perangkat.")
                Destination.SETTINGS -> InfoScreen("Ruang kerja", "Build awal LCAM. Engine pemrosesan masih passthrough; AI dan LUT belum aktif.")
            }
        }
    }
}

@Composable
private fun InfoScreen(title: String, body: String) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14212C), Color(0xFF090D13)))).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .08f), RoundedCornerShape(28.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(body, color = Color(0xFFB8C4D0), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
