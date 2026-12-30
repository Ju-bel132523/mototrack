package id.mototrack.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.util.Locale

private val Bg = Color(0xFF090F1B)
private val Panel = Color(0xFF121D2D)
private val Blue = Color(0xFF4B8DFF)
private val Muted = Color(0xFF9AAAC0)

class MainActivity : ComponentActivity() {
    private var pendingStart = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val locationOk = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (locationOk && pendingStart) startTracking()
            pendingStart = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MotoTrackScreen(
            onStart = { ensurePermissionsAndStart() },
            onPauseTrip = { sendServiceAction(TrackingService.ACTION_PAUSE) },
            onResumeTrip = { sendServiceAction(TrackingService.ACTION_RESUME) },
            onFinish = { sendServiceAction(TrackingService.ACTION_FINISH) }
        ) }
    }

    private fun ensurePermissionsAndStart() {
        val required = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) required += Manifest.permission.POST_NOTIFICATIONS
        val missing = required.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startTracking()
        else {
            pendingStart = true
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startTracking() {
        val intent = Intent(this, TrackingService::class.java).apply { action = TrackingService.ACTION_START }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun sendServiceAction(action: String) {
        startService(Intent(this, TrackingService::class.java).apply { this.action = action })
    }
}

@Composable
private fun MotoTrackScreen(
    onStart: () -> Unit,
    onPauseTrip: () -> Unit,
    onResumeTrip: () -> Unit,
    onFinish: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var snapshot by remember { mutableStateOf(TripStore.read(context)) }
    var history by remember { mutableStateOf(TripStore.history(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            snapshot = TripStore.read(context)
            history = TripStore.history(context)
            delay(1000)
        }
    }

    val active = snapshot.status == "RUNNING"
    val paused = snapshot.status == "PAUSED"

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Blue, background = Bg, surface = Panel
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 28.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("MOTOTRACK", color = Color.White, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                            Text("GPS ride computer", color = Muted, fontSize = 12.sp)
                        }
                        Text("● GPS", color = if (snapshot.gpsFix) Color(0xFF53D69A) else Muted, fontSize = 12.sp)
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(26.dp)) {
                        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("KECEPATAN SEKARANG", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(snapshot.speedKmh.toInt().toString(), color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Bold)
                                Text(" km/j", color = Muted, modifier = Modifier.padding(bottom = 14.dp))
                            }
                            HorizontalDivider(color = Color(0xFF26364B))
                            Spacer(Modifier.height(16.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                Metric("TRIP", String.format(Locale.US, "%.2f km", snapshot.tripKm))
                                Metric("ODOMETER", String.format(Locale.US, "%.2f km", snapshot.odometerKm))
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                Metric("RATA-RATA", String.format(Locale.US, "%.1f km/j", snapshot.averageKmh))
                                Metric("MAKSIMUM", String.format(Locale.US, "%.1f km/j", snapshot.maxKmh))
                            }
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(18.dp)) {
                            Text("STATUS PERJALANAN", color = Muted, fontSize = 11.sp, letterSpacing = 1.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                when (snapshot.status) {
                                    "RUNNING" -> "Trip sedang berjalan"
                                    "PAUSED" -> "Trip dijeda"
                                    else -> "Belum ada trip aktif"
                                },
                                color = Color.White, fontWeight = FontWeight.SemiBold
                            )
                            Text("Durasi: ${formatDuration(snapshot.durationSec)} · Akurasi GPS: ${if (snapshot.accuracyM > 0) "${snapshot.accuracyM.toInt()} m" else "--"}",
                                color = Muted, fontSize = 12.sp)
                        }
                    }
                }
                item {
                    when {
                        active -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onPauseTrip, modifier = Modifier.weight(1f)) { Text("PAUSE") }
                            Button(onClick = onFinish, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8424C))) { Text("FINISH") }
                        }
                        paused -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onResumeTrip, modifier = Modifier.weight(1f)) { Text("LANJUTKAN") }
                            Button(onClick = onFinish, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8424C))) { Text("FINISH") }
                        }
                        else -> Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("MULAI TRIP", fontWeight = FontWeight.Bold) }
                    }
                }
                item {
                    Text("RIWAYAT TRIP", color = Color.White, fontWeight = FontWeight.Bold)
                }
                if (history.isEmpty()) {
                    item { Text("Belum ada perjalanan tersimpan.", color = Muted, fontSize = 13.sp) }
                } else {
                    items(history) { trip ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                            Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(trip.dateLabel, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("${formatDuration(trip.durationSec)} · ${trip.averageKmh.toInt()} km/j rata-rata", color = Muted, fontSize = 12.sp)
                                }
                                Text(String.format(Locale.US, "%.2f km", trip.distanceKm), color = Blue, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                item {
                    Text("Catatan: GPS dapat memiliki selisih. Aktifkan izin lokasi dan jangan paksa berhenti aplikasi saat merekam.", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

private fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%dj %02dm".format(h, m) else "%02dm %02dd".format(m, s)
}
