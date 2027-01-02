package id.mototrack.app

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.Locale

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

private fun arrowIcon(size: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val s = size.toFloat()
    val path = Path().apply {
        moveTo(s * 0.5f, s * 0.08f); lineTo(s * 0.86f, s * 0.9f)
        lineTo(s * 0.5f, s * 0.72f); lineTo(s * 0.14f, s * 0.9f); close()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.rgb(239, 68, 68)
    canvas.drawPath(path, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = s * 0.07f
    paint.color = android.graphics.Color.WHITE
    canvas.drawPath(path, paint)
    return bitmap
}

private class Scene(val map: MapLibreMap, val done: GeoJsonSource, val rider: GeoJsonSource, val symbol: SymbolLayer)

@Composable
private fun Handlebar(modifier: Modifier) {
    Canvas(modifier.fillMaxWidth().height(210.dp)) {
        val w = size.width
        val h = size.height
        val dark = Color(0xFF111827)
        val grip = Color(0xFF030712)
        // spion
        drawLine(dark, Offset(w * 0.24f, h * 0.62f), Offset(w * 0.15f, h * 0.22f), 14f, StrokeCap.Round)
        drawLine(dark, Offset(w * 0.76f, h * 0.62f), Offset(w * 0.85f, h * 0.22f), 14f, StrokeCap.Round)
        drawOval(dark, Offset(w * 0.02f, h * 0.06f), Size(w * 0.24f, h * 0.24f))
        drawOval(dark, Offset(w * 0.74f, h * 0.06f), Size(w * 0.24f, h * 0.24f))
        drawOval(Color(0xFF94A3B8), Offset(w * 0.045f, h * 0.09f), Size(w * 0.19f, h * 0.18f))
        drawOval(Color(0xFF94A3B8), Offset(w * 0.765f, h * 0.09f), Size(w * 0.19f, h * 0.18f))
        // stang dan grip
        drawLine(dark, Offset(w * 0.04f, h * 0.72f), Offset(w * 0.5f, h * 0.62f), 46f, StrokeCap.Round)
        drawLine(dark, Offset(w * 0.5f, h * 0.62f), Offset(w * 0.96f, h * 0.72f), 46f, StrokeCap.Round)
        drawLine(grip, Offset(w * 0.04f, h * 0.72f), Offset(w * 0.2f, h * 0.685f), 72f, StrokeCap.Round)
        drawLine(grip, Offset(w * 0.8f, h * 0.685f), Offset(w * 0.96f, h * 0.72f), 72f, StrokeCap.Round)
        // batok depan
        drawRoundRect(Color(0xFFB91C1C), Offset(w * 0.28f, h * 0.55f), Size(w * 0.44f, h * 0.6f), CornerRadius(90f, 90f))
        drawRoundRect(grip, Offset(w * 0.36f, h * 0.63f), Size(w * 0.28f, h * 0.22f), CornerRadius(30f, 30f))
    }
}

@Composable
fun MapReplayDialog(trip: TripRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val points = remember(trip) { trip.route.map { LatLng(it.lat, it.lon) } }
    val meters = remember(trip) {
        val result = FloatArray(points.size)
        val step = FloatArray(1)
        for (i in 1 until points.size) {
            Location.distanceBetween(points[i - 1].latitude, points[i - 1].longitude, points[i].latitude, points[i].longitude, step)
            result[i] = result[i - 1] + step[0]
        }
        result
    }
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(40) }
    var mode by remember { mutableStateOf("POV") }
    var scene by remember { mutableStateOf<Scene?>(null) }
    var bearing by remember { mutableDoubleStateOf(0.0) }

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true))
    }

    fun pointAt(distance: Float): Pair<Int, LatLng> {
        var i = 1
        while (i < points.size - 1 && meters[i] < distance) i++
        val a = points[i - 1]
        val b = points[i]
        val length = meters[i] - meters[i - 1]
        val t = if (length > 0f) ((distance - meters[i - 1]) / length).coerceIn(0f, 1f).toDouble() else 0.0
        return i to LatLng(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
    }

    fun headingAt(distance: Float): Double? {
        val from = pointAt((distance - 15f).coerceAtLeast(0f)).second
        val to = pointAt((distance + 60f).coerceAtMost(meters.last())).second
        val result = FloatArray(2)
        Location.distanceBetween(from.latitude, from.longitude, to.latitude, to.longitude, result)
        return if (result[0] < 3f) null else result[1].toDouble()
    }

    fun render(snap: Boolean) {
        val s = scene ?: return
        val distance = meters.last() * progress
        val (i, here) = pointAt(distance)
        headingAt(distance)?.let { target ->
            val turn = ((target - bearing + 540.0) % 360.0) - 180.0
            bearing = (bearing + turn * (if (snap) 1.0 else 0.08) + 360.0) % 360.0
        }
        val path = points.subList(0, i) + here
        s.done.setGeoJson(LineString.fromLngLats(path.map { Point.fromLngLat(it.longitude, it.latitude) }))
        s.rider.setGeoJson(Point.fromLngLat(here.longitude, here.latitude))
        s.symbol.setProperties(iconRotate(bearing.toFloat()), visibility(if (mode == "POV") Property.NONE else Property.VISIBLE))
        if (mode == "PETA") {
            s.map.setPadding(0, 0, 0, 0)
            runCatching {
                val bounds = LatLngBounds.Builder().includes(points).build()
                s.map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, (48 * density).toInt()))
            }
        } else {
            val pov = mode == "POV"
            s.map.setPadding(0, (mapView.height * (if (pov) 0.35f else 0.25f)).toInt(), 0, 0)
            s.map.moveCamera(CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(here).bearing(bearing)
                    .zoom(if (pov) 17.5 else 16.0).tilt(if (pov) 60.0 else 45.0).build()
            ))
        }
    }

    DisposableEffect(Unit) {
        mapView.onCreate(null)
        mapView.onStart()
        mapView.onResume()
        mapView.getMapAsync { map ->
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isAttributionEnabled = false
            map.setStyle(Style.Builder().fromUri(STYLE_URL)) { style ->
                val line = LineString.fromLngLats(points.map { Point.fromLngLat(it.longitude, it.latitude) })
                val full = GeoJsonSource("full", line)
                val done = GeoJsonSource("done", line)
                val rider = GeoJsonSource("rider", Point.fromLngLat(points.first().longitude, points.first().latitude))
                style.addSource(full)
                style.addSource(done)
                style.addSource(rider)
                style.addImage("arrow", arrowIcon((48 * density).toInt()))
                style.addLayer(LineLayer("full-line", "full").withProperties(lineColor("#64748B"), lineWidth(6f), lineOpacity(0.5f), lineCap(Property.LINE_CAP_ROUND)))
                style.addLayer(LineLayer("done-line", "done").withProperties(lineColor("#2563EB"), lineWidth(10f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                val symbol = SymbolLayer("rider-icon", "rider").withProperties(
                    iconImage("arrow"), iconAllowOverlap(true), iconIgnorePlacement(true),
                    iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP)
                )
                style.addLayer(symbol)
                scene = Scene(map, done, rider, symbol)
                render(true)
            }
        }
        onDispose { scene = null; mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        if (progress >= 1f) progress = 0f
        render(true)
        var last = withFrameNanos { it }
        while (progress < 1f) {
            val now = withFrameNanos { it }
            progress = (progress + (now - last) / 1_000_000_000f / seconds).coerceAtMost(1f)
            last = now
            render(false)
        }
        playing = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFFE2E8F0))) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
            if (scene == null) Text("Memuat peta... (butuh internet)", Modifier.align(Alignment.Center), color = Color.Black)
            if (mode == "POV") Handlebar(Modifier.align(Alignment.BottomCenter))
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
                    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row {
                            listOf("POV", "3D", "PETA").forEach { m ->
                                TextButton(onClick = { mode = m; render(true) }) { Text(m, fontWeight = if (mode == m) FontWeight.Black else FontWeight.Normal) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Durasi", fontSize = 12.sp)
                            listOf(20, 40, 60, 120).forEach { s ->
                                TextButton(onClick = { seconds = s }) { Text("${s}d", fontWeight = if (seconds == s) FontWeight.Black else FontWeight.Normal) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { playing = true }) { Text("PLAY") }
                            OutlinedButton(onClick = { progress = 0f; render(true) }) { Text("ULANG") }
                            TextButton(onClick = onDismiss) { Text("TUTUP") }
                        }
                    }
                }
                Text("OpenFreeMap © OpenMapTiles · Data © OpenStreetMap", fontSize = 10.sp, color = Color.Black, modifier = Modifier.background(Color(0xCCFFFFFF)))
            }
        }
    }
}
