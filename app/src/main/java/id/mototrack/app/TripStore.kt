package id.mototrack.app

import android.content.Context
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RoutePoint(val lat: Double, val lon: Double, val time: Long)
data class TripSnapshot(
    val status: String = "IDLE", val tripKm: Double = 0.0, val odometerKm: Double = 0.0,
    val speedKmh: Double = 0.0, val averageKmh: Double = 0.0, val maxKmh: Double = 0.0,
    val durationSec: Long = 0, val accuracyM: Float = 0f, val gpsFix: Boolean = false
)
data class TripRecord(
    val dateLabel: String, val distanceKm: Double, val durationSec: Long, val averageKmh: Double,
    val startMs: Long = 0L, val endMs: Long = 0L, val route: List<RoutePoint> = emptyList(),
    val kind: String = "TRIP"
)
object TripStore {
    private const val PREF = "mototrack_data"
    private const val KEY_HISTORY = "history"
    fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun themeMode(context: Context) = prefs(context).getString("theme_mode", "AUTO") ?: "AUTO"
    fun setThemeMode(context: Context, mode: String) { prefs(context).edit().putString("theme_mode", mode).apply() }
    fun read(context: Context): TripSnapshot {
        val p = prefs(context)
        return TripSnapshot(p.getString("status", "IDLE") ?: "IDLE", p.getFloat("trip_km", 0f).toDouble(),
            p.getFloat("odometer_km", 0f).toDouble(), p.getFloat("speed_kmh", 0f).toDouble(),
            p.getFloat("average_kmh", 0f).toDouble(), p.getFloat("max_kmh", 0f).toDouble(),
            p.getLong("duration_sec", 0), p.getFloat("accuracy_m", 0f), p.getBoolean("gps_fix", false))
    }
    private fun routeToJson(route: List<RoutePoint>): JSONArray = JSONArray().also { a -> route.forEach { a.put(JSONObject().put("lat",it.lat).put("lon",it.lon).put("time",it.time)) } }
    private fun jsonToRoute(a: JSONArray?): List<RoutePoint> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { RoutePoint(it.optDouble("lat"), it.optDouble("lon"), it.optLong("time")) } }
    }
    fun activeRoute(context: Context): List<RoutePoint> = try { jsonToRoute(JSONArray(prefs(context).getString("active_route", "[]"))) } catch (_: Exception) { emptyList() }
    fun saveActiveRoute(context: Context, route: List<RoutePoint>) { prefs(context).edit().putString("active_route", routeToJson(route).toString()).apply() }
    fun history(context: Context): List<TripRecord> {
        val a = try { JSONArray(prefs(context).getString(KEY_HISTORY, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o ->
            TripRecord(o.optString("date"), o.optDouble("distance"), o.optLong("duration"), o.optDouble("average"),
                o.optLong("start"), o.optLong("end"), jsonToRoute(o.optJSONArray("route")), o.optString("kind", "TRIP"))
        } }.reversed()
    }
    fun addHistory(context: Context, r: TripRecord) {
        val old = try { JSONArray(prefs(context).getString(KEY_HISTORY, "[]")) } catch (_: Exception) { JSONArray() }
        val next = JSONArray(); for (i in maxOf(0, old.length()-99) until old.length()) next.put(old.getJSONObject(i))
        next.put(JSONObject().put("date",r.dateLabel).put("distance",r.distanceKm).put("duration",r.durationSec)
            .put("average",r.averageKmh).put("start",r.startMs).put("end",r.endMs).put("route",routeToJson(r.route)).put("kind",r.kind))
        prefs(context).edit().putString(KEY_HISTORY,next.toString()).putString("active_route","[]").apply()
    }
    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    fun dateKey(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))
    fun todayLabel(): String = SimpleDateFormat("dd MMM yyyy", Locale("id","ID")).format(Date())
}
