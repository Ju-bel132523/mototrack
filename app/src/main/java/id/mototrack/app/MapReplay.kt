package id.mototrack.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.util.Locale

private fun emojiIcon(context: Context, emoji: String, mirror: Boolean = false): BitmapDrawable {
    val size = (44 * context.resources.displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    if (mirror) canvas.scale(-1f, 1f, size / 2f, size / 2f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * 0.75f; textAlign = Paint.Align.CENTER }
    canvas.drawText(emoji, size / 2f, size * 0.76f, paint)
    return BitmapDrawable(context.resources, bitmap)
}

private fun pin(map: MapView, position: GeoPoint, drawable: BitmapDrawable) = Marker(map).apply {
    this.position = position
    icon = drawable
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    setInfoWindow(null)
}

@Composable
fun MapReplayDialog(trip: TripRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val points = remember(trip) { trip.route.map { GeoPoint(it.lat, it.lon) } }
    val meters = remember(trip) {
        val result = FloatArray(points.size)
        val step = FloatArray(1)
        for (i in 1 until points.size) {
            Location.distanceBetween(points[i - 1].latitude, points[i - 1].longitude, points[i].latitude, points[i].longitude, step)
            result[i] = result[i - 1] + step[0]
        }
        result
    }
    val motorLeft = remember { emojiIcon(context, "\uD83C\uDFCD\uFE0F") }
    val motorRight = remember { emojiIcon(context, "\uD83C\uDFCD\uFE0F", true) }
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(20) }
    var follow by remember { mutableStateOf(true) }

    val map = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        Configuration.getInstance().osmdroidBasePath = File(context.cacheDir, "osmdroid")
        Configuration.getInstance().osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        }
    }
    val done = remember { Polyline(map).apply { outlinePaint.color = android.graphics.Color.rgb(37, 99, 235); outlinePaint.strokeWidth = 16f } }
    val rider = remember { pin(map, points.first(), motorRight) }

    fun showAll() {
        if (map.width > 0) map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), true, 120)
    }

    DisposableEffect(Unit) {
        val full = Polyline(map).apply { setPoints(points); outlinePaint.color = android.graphics.Color.argb(110, 100, 116, 139); outlinePaint.strokeWidth = 10f }
        map.overlays.add(full)
        map.overlays.add(done)
        map.overlays.add(pin(map, points.first(), emojiIcon(context, "\uD83D\uDFE2")))
        map.overlays.add(pin(map, points.last(), emojiIcon(context, "\uD83C\uDFC1")))
        map.overlays.add(rider)
        map.addOnFirstLayoutListener { _, _, _, _, _ -> map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), false, 120) }
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        if (progress >= 1f) progress = 0f
        if (follow) map.controller.setZoom(16.0)
        var last = withFrameNanos { it }
        while (progress < 1f) {
            val now = withFrameNanos { it }
            progress = (progress + (now - last) / 1_000_000_000f / seconds).coerceAtMost(1f)
            last = now
        }
        playing = false
        showAll()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize(), update = { view ->
                val target = meters.last() * progress
                var i = 1
                while (i < points.size - 1 && meters[i] < target) i++
                val a = points[i - 1]
                val b = points[i]
                val length = meters[i] - meters[i - 1]
                val t = if (length > 0f) ((target - meters[i - 1]) / length).coerceIn(0f, 1f).toDouble() else 0.0
                val here = GeoPoint(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
                done.setPoints(points.subList(0, i) + here)
                rider.position = here
                if (b.longitude != a.longitude) rider.icon = if (b.longitude > a.longitude) motorRight else motorLeft
                if (playing && follow) view.controller.setCenter(here)
                view.invalidate()
            })

            if (playing) Box(Modifier.fillMaxSize().clickable { playing = false })

            Column(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp)
                    .background(Color(0xDD0F172A), RoundedCornerShape(16.dp)).padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(trip.dateLabel, color = Color.White, fontSize = 13.sp)
                Text(String.format(Locale.US, "%.2f km", trip.distanceKm * progress), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }

            Column(Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!playing) Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 6.dp) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Durasi", fontSize = 12.sp)
                            listOf(10, 20, 40, 60).forEach { s ->
                                TextButton(onClick = { seconds = s }) { Text("${s}d", fontWeight = if (seconds == s) FontWeight.Black else FontWeight.Normal) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Kamera ikut motor", fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            Switch(checked = follow, onCheckedChange = { follow = it; if (!it) showAll() })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { playing = true }) { Text("PLAY") }
                            OutlinedButton(onClick = { progress = 0f; showAll() }) { Text("ULANG") }
                            TextButton(onClick = onDismiss) { Text("TUTUP") }
                        }
                    }
                }
                Text("© OpenStreetMap contributors", fontSize = 10.sp, color = Color.Black, modifier = Modifier.background(Color(0xCCFFFFFF)))
            }
        }
    }
}
