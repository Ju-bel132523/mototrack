package id.mototrack.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import com.google.android.gms.location.*
import kotlin.math.max
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrackingService : Service() {
    companion object {
        const val ACTION_START = "id.mototrack.START"
        const val ACTION_START_ORDER = "id.mototrack.START_ORDER"
        const val ACTION_ARM_ORDER = "id.mototrack.ARM_ORDER"
        const val ACTION_DISARM_ORDER = "id.mototrack.DISARM_ORDER"
        const val ACTION_PAUSE = "id.mototrack.PAUSE"
        const val ACTION_RESUME = "id.mototrack.RESUME"
        const val ACTION_FINISH = "id.mototrack.FINISH"
        const val ACTION_FINISH_ORDER = "id.mototrack.FINISH_ORDER"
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
    private var paused = false
    private var orderMode = false
    private var orderArmed = false
    private val route = mutableListOf<RoutePoint>()

    override fun onCreate() { super.onCreate(); fused = LocationServices.getFusedLocationProviderClient(this); createChannel() }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            restoreAfterProcessRestart()
        } else when (intent.action) {
            ACTION_START -> startTrip(false)
            ACTION_ARM_ORDER -> armOrderDetection()
            ACTION_DISARM_ORDER -> disarmOrderDetection()
            ACTION_START_ORDER -> if (TripStore.read(this).status == "IDLE") startTrip(true)
            ACTION_PAUSE -> pauseTrip()
            ACTION_RESUME -> resumeTrip()
            ACTION_FINISH, ACTION_FINISH_ORDER -> finishTrip()
        }
        return START_STICKY
    }
    private fun startTrip(isOrder: Boolean) {
        if (TripStore.read(this).status == "RUNNING" || TripStore.read(this).status == "PAUSED") return
        distanceM = 0.0; maxSpeed = 0.0; elapsedBeforePause = 0L
        startedAtMs = System.currentTimeMillis(); segmentStartMs = startedAtMs; lastLocation = null
        TripStore.prefs(this).edit().putLong("active_started_at", startedAtMs).apply()
        paused = false; orderMode = isOrder; orderArmed = TripStore.prefs(this).getBoolean("order_armed", orderArmed); route.clear(); route.addAll(TripStore.activeRoute(this))
        TripStore.saveActiveRoute(this, route)
        save("RUNNING", 0.0, 0, 0.0, 0.0, 0f, false)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification(if (isOrder) "Order Gojek direkam" else "Trip sedang direkam"), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIFICATION_ID, notification("Trip sedang direkam"))
        requestLocations()
    }
    private fun armOrderDetection() {
        orderArmed = true
        TripStore.prefs(this).edit().putBoolean("order_armed", true).apply()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification("Menunggu order Gojek · Auto Record aktif"), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIFICATION_ID, notification("Menunggu order Gojek · Auto Record aktif"))
    }
    private fun disarmOrderDetection() {
        orderArmed = false
        TripStore.prefs(this).edit().putBoolean("order_armed", false).apply()
        if (TripStore.read(this).status != "IDLE") finishTrip() else { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    }
    private fun restoreAfterProcessRestart() {
        val old = TripStore.read(this)
        orderArmed = TripStore.prefs(this).getBoolean("order_armed", false)
        if (old.status != "RUNNING" && old.status != "PAUSED") {
            if (orderArmed) armOrderDetection() else stopSelf()
            return
        }
        distanceM = old.tripKm * 1000.0
        maxSpeed = old.maxKmh
        elapsedBeforePause = old.durationSec
        startedAtMs = TripStore.prefs(this).getLong("active_started_at", System.currentTimeMillis())
        segmentStartMs = System.currentTimeMillis()
        orderMode = TripStore.prefs(this).getBoolean("order_mode", false)
        route.clear(); route.addAll(TripStore.activeRoute(this))
        paused = old.status == "PAUSED"
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification("Pemulihan rekaman GPS"), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIFICATION_ID, notification("Pemulihan rekaman GPS"))
        if (!paused) requestLocations()
    }
    private fun requestLocations() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L).setMinUpdateIntervalMillis(1000L).setMinUpdateDistanceMeters(3f).build()
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                if (loc.accuracy > 35f) { saveCurrent(loc, false); return }
                val previous = lastLocation
                if (previous != null) {
                    val delta = previous.distanceTo(loc).toDouble(); val dt = max(1L, (loc.time-previous.time)/1000L)
                    if (delta >= 2.0 && delta/dt <= 55.0) distanceM += delta
                }
                lastLocation = loc
                val speed = if (loc.hasSpeed()) loc.speed*3.6 else 0.0
                maxSpeed = max(maxSpeed, speed.toDouble())
                if (route.isEmpty() || route.last().let { haversine(it.lat,it.lon,loc.latitude,loc.longitude) } >= 0.008) {
                                        route.add(RoutePoint(loc.latitude, loc.longitude, loc.time)); if (route.size > 2500) { val thin = route.filterIndexed { i, _ -> i % 2 == 0 || i == route.lastIndex }; route.clear(); route.addAll(thin) }
                    TripStore.saveActiveRoute(this@TrackingService, route)
                }
                saveCurrent(loc, true); updateNotification()
            }
        }
        try { fused.requestLocationUpdates(request, callback!!, mainLooper) } catch (_: SecurityException) { finishTrip() }
    }
    private fun saveCurrent(location: Location, fix: Boolean) {
        val elapsed = elapsedBeforePause + if (paused) 0 else (System.currentTimeMillis()-segmentStartMs)/1000L
        val speed = if (location.hasSpeed()) location.speed*3.6 else 0.0
        val avg = if (elapsed>0) (distanceM/1000.0)/(elapsed/3600.0) else 0.0
        val old = TripStore.read(this)
        save(if (paused) "PAUSED" else "RUNNING", distanceM/1000.0, elapsed, avg, maxSpeed, location.accuracy, fix, speed, old.odometerKm)
    }
    private fun pauseTrip() {
        if (paused || TripStore.read(this).status != "RUNNING") return
        elapsedBeforePause += (System.currentTimeMillis()-segmentStartMs)/1000L; paused = true
        callback?.let { fused.removeLocationUpdates(it) }; callback = null
        val old=TripStore.read(this); save("PAUSED",distanceM/1000.0,elapsedBeforePause,average(),maxSpeed,old.accuracyM,old.gpsFix,0.0,old.odometerKm); updateNotification()
    }
    private fun resumeTrip() {
        if (!paused) return
        paused=false; segmentStartMs=System.currentTimeMillis(); lastLocation=null; requestLocations(); updateNotification()
    }
    private fun finishTrip() {
        val old=TripStore.read(this)
        if (old.status == "IDLE") { stopSelf(); return }
        val elapsed=elapsedBeforePause + if (paused) 0 else (System.currentTimeMillis()-segmentStartMs)/1000L
        val km=distanceM/1000.0; val avg=if (elapsed>0) km/(elapsed/3600.0) else 0.0
        if (km>0.005) {
            val now=System.currentTimeMillis(); val date=SimpleDateFormat("dd MMM yyyy, HH:mm",Locale("id","ID")).format(Date(now))
            TripStore.addHistory(this,TripRecord(date,km,elapsed,avg,startedAtMs,now,route.toList(),if(orderMode) "ORDER" else "TRIP"))
        } else TripStore.saveActiveRoute(this, emptyList())
        save("IDLE",0.0,0,0.0,0.0,0f,false,0.0,old.odometerKm+km)
        callback?.let { fused.removeLocationUpdates(it) }; callback=null
        if (orderArmed) {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification("Order selesai · Menunggu order berikutnya"), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(NOTIFICATION_ID, notification("Order selesai · Menunggu order berikutnya"))
        } else { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    }
    private fun average(): Double { val e=elapsedBeforePause+if(paused) 0 else (System.currentTimeMillis()-segmentStartMs)/1000L; return if(e>0) (distanceM/1000.0)/(e/3600.0) else 0.0 }
    private fun save(status:String,tripKm:Double,duration:Long,avg:Double,max:Double,accuracy:Float,fix:Boolean,speed:Double=0.0,odometer:Double=TripStore.read(this).odometerKm) {
        TripStore.prefs(this).edit().putString("status",status).putFloat("trip_km",tripKm.toFloat()).putFloat("odometer_km",odometer.toFloat()).putFloat("speed_kmh",speed.toFloat()).putFloat("average_kmh",avg.toFloat()).putFloat("max_kmh",max.toFloat()).putLong("duration_sec",duration).putFloat("accuracy_m",accuracy).putBoolean("gps_fix",fix).putBoolean("order_mode",orderMode).apply()
    }
    private fun createChannel() { if(Build.VERSION.SDK_INT>=26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL_ID,"MotoTrack GPS",NotificationManager.IMPORTANCE_LOW)) }
    private fun notification(message:String):Notification { val b=if(Build.VERSION.SDK_INT>=26) Notification.Builder(this,CHANNEL_ID) else Notification.Builder(this); return b.setContentTitle("MotoTrack").setContentText(message).setSmallIcon(android.R.drawable.ic_menu_mylocation).setOngoing(true).build() }
    private fun updateNotification() { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,notification(if(paused) "Trip dijeda" else if(orderMode) "Merekam perjalanan order" else "GPS merekam perjalanan")) }
    override fun onDestroy() { callback?.let { fused.removeLocationUpdates(it) }; super.onDestroy() }
    override fun onBind(intent:Intent?):IBinder?=null
    private fun haversine(a:Double,b:Double,c:Double,d:Double):Double { val r=6371000.0; val p=Math.toRadians(c-a); val q=Math.toRadians(d-b); val x=kotlin.math.sin(p/2)*kotlin.math.sin(p/2)+kotlin.math.cos(Math.toRadians(a))*kotlin.math.cos(Math.toRadians(c))*kotlin.math.sin(q/2)*kotlin.math.sin(q/2); return r*2*kotlin.math.atan2(kotlin.math.sqrt(x),kotlin.math.sqrt(1-x)) }
}
