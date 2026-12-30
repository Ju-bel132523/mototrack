package id.mototrack.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TripSnapshot(
    val status: String = "IDLE",
    val tripKm: Double = 0.0,
    val odometerKm: Double = 0.0,
    val speedKmh: Double = 0.0,
    val averageKmh: Double = 0.0,
    val maxKmh: Double = 0.0,
    val durationSec: Long = 0,
    val accuracyM: Float = 0f,
    val gpsFix: Boolean = false
)

data class TripRecord(
    val dateLabel: String,
    val distanceKm: Double,
    val durationSec: Long,
    val averageKmh: Double
)

object TripStore {
    private const val PREF = "mototrack_data"
    private const val KEY_HISTORY = "history"

    fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun read(context: Context): TripSnapshot {
        val p = prefs(context)
        return TripSnapshot(
            status = p.getString("status", "IDLE") ?: "IDLE",
            tripKm = p.getFloat("trip_km", 0f).toDouble(),
            odometerKm = p.getFloat("odometer_km", 0f).toDouble(),
            speedKmh = p.getFloat("speed_kmh", 0f).toDouble(),
            averageKmh = p.getFloat("average_kmh", 0f).toDouble(),
            maxKmh = p.getFloat("max_kmh", 0f).toDouble(),
            durationSec = p.getLong("duration_sec", 0),
            accuracyM = p.getFloat("accuracy_m", 0f),
            gpsFix = p.getBoolean("gps_fix", false)
        )
    }

    fun history(context: Context): List<TripRecord> {
        val array = try { JSONArray(prefs(context).getString(KEY_HISTORY, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            TripRecord(o.optString("date"), o.optDouble("distance"), o.optLong("duration"), o.optDouble("average"))
        }.reversed()
    }

    fun addHistory(context: Context, record: TripRecord) {
        val old = try { JSONArray(prefs(context).getString(KEY_HISTORY, "[]")) } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        val start = maxOf(0, old.length() - 99)
        for (i in start until old.length()) next.put(old.getJSONObject(i))
        next.put(JSONObject().put("date", record.dateLabel).put("distance", record.distanceKm)
            .put("duration", record.durationSec).put("average", record.averageKmh))
        prefs(context).edit().putString(KEY_HISTORY, next.toString()).apply()
    }
}
