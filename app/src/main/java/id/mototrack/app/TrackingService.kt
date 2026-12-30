package id.mototrack.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import com.google.android.gms.location.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

class TrackingService : Service() {
    companion object {
        const val ACTION_START = "id.mototrack.START"
        const val ACTION_PAUSE = "id.mototrack.PAUSE"
        const val ACTION_RESUME = "id.mototrack.RESUME"
        const val ACTION_FINISH = "id.mototrack.FINISH"
        private const val CHANNEL_ID = "mototrack_tracking"
        private const val NOTIFICATION_ID = 42
    }

    private lateinit var fused: FusedLocationProviderClient
    private var callback: LocationCallback? = null
    private var lastLocation: Location? = null
    private var distanceM = 0.0
    private var maxSpeed = 0.0
    private var elapsedBeforePause = 0L
    private var segmentStartMs = 0L
    private var startedAtMs = 0L
    private var lastPersistMs = 0L
    private var paused = false

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTrip()
            ACTION_PAUSE -> pauseTrip()
            ACTION_RESUME -> resumeTrip()
            ACTION_FINISH -> finishTrip()
        }
        return START_STICKY
    }

    private fun startTrip() {
        if (TripStore.read(this).status == "RUNNING" || TripStore.read(this).status == "PAUSED") return
        distanceM = 0.0
        maxSpeed = 0.0
        elapsedBeforePause = 0L
        startedAtMs = System.currentTimeMillis()
        segmentStartMs = startedAtMs
        lastLocation = null
        paused = false
        save("RUNNING", 0.0, 0, 0.0, 0.0, 0f, false)
        startForeground(NOTIFICATION_ID, notification("Trip sedang direkam"))
        requestLocations()
    }

    private fun requestLocations() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMinUpdateDistanceMeters(3f)
            .build()
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                if (loc.accuracy > 35f) {
                    saveCurrent(loc, false)
                    return
                }
                val previous = lastLocation
                if (previous != null) {
                    val delta = previous.distanceTo(loc).toDouble()
                    val dt = max(1L, (loc.time - previous.time) / 1000L)
                    val impliedSpeed = delta / dt
                    // Filter GPS jumps: reject poor fixes and implausible movement above 55 m/s.
                    if (delta >= 2.0 && impliedSpeed <= 55.0) distanceM += delta
                }
                lastLocation = loc
                val speed = if (loc.hasSpeed()) (loc.speed * 3.6).toDouble() else 0.0
                maxSpeed = max(maxSpeed, speed)
                saveCurrent(loc, true)
                updateNotification()
            }
        }
        try {
            fused.requestLocationUpdates(request, callback!!, mainLooper)
        } catch (_: SecurityException) {
            finishTrip()
        }
    }

    private fun saveCurrent(location: Location, fix: Boolean) {
        val elapsed = elapsedBeforePause + if (paused) 0 else (System.currentTimeMillis() - segmentStartMs) / 1000L
        val speed = if (location.hasSpeed()) (location.speed * 3.6).toDouble() else 0.0
        val avg = if (elapsed > 0) (distanceM / 1000.0) / (elapsed / 3600.0) else 0.0
        val oldOdo = TripStore.read(this).odometerKm
        save(if (paused) "PAUSED" else "RUNNING", distanceM / 1000.0, elapsed, avg, maxSpeed, location.accuracy, fix, speed, oldOdo)
    }

    private fun pauseTrip() {
        if (paused) return
        elapsedBeforePause += (System.currentTimeMillis() - segmentStartMs) / 1000L
        paused = true
        callback?.let { fused.removeLocationUpdates(it) }
        callback = null
        val old = TripStore.read(this)
        save("PAUSED", distanceM / 1000.0, elapsedBeforePause, average(), maxSpeed, old.accuracyM, old.gpsFix, 0.0, old.odometerKm)
        updateNotification()
    }

    private fun resumeTrip() {
        if (!paused) return
        paused = false
        segmentStartMs = System.currentTimeMillis()
        lastLocation = null
        requestLocations()
        updateNotification()
    }

    private fun finishTrip() {
        val old = TripStore.read(this)
        val elapsed = elapsedBeforePause + if (paused) 0 else (System.currentTimeMillis() - segmentStartMs) / 1000L
        val km = distanceM / 1000.0
        val avg = if (elapsed > 0) km / (elapsed / 3600.0) else 0.0
        if (km > 0.005) {
            val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date())
            TripStore.addHistory(this, TripRecord(date, km, elapsed, avg))
        }
        save("IDLE", 0.0, 0, 0.0, 0.0, 0f, false, 0.0, old.odometerKm + km)
        callback?.let { fused.removeLocationUpdates(it) }
        callback = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun average(): Double {
        val elapsed = elapsedBeforePause + if (paused) 0 else (System.currentTimeMillis() - segmentStartMs) / 1000L
        return if (elapsed > 0) (distanceM / 1000.0) / (elapsed / 3600.0) else 0.0
    }

    private fun save(
        status: String, tripKm: Double, duration: Long, avg: Double, max: Double,
        accuracy: Float, fix: Boolean, speed: Double = 0.0,
        odometer: Double = TripStore.read(this).odometerKm
    ) {
        TripStore.prefs(this).edit()
            .putString("status", status)
            .putFloat("trip_km", tripKm.toFloat())
            .putFloat("odometer_km", odometer.toFloat())
            .putFloat("speed_kmh", speed.toFloat())
            .putFloat("average_kmh", avg.toFloat())
            .putFloat("max_kmh", max.toFloat())
            .putLong("duration_sec", duration)
            .putFloat("accuracy_m", accuracy)
            .putBoolean("gps_fix", fix)
            .apply()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "MotoTrack GPS", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            android.app.Notification.Builder(this, CHANNEL_ID) else android.app.Notification.Builder(this)
        return builder.setContentTitle("MotoTrack")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val status = if (paused) "Trip dijeda" else "GPS merekam perjalanan"
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(status))
    }

    override fun onDestroy() {
        callback?.let { fused.removeLocationUpdates(it) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
