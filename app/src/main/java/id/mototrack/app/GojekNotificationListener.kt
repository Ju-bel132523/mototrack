package id.mototrack.app

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Locale

/**
 * Notification text is not a guaranteed Gojek order-state API. This listener uses
 * conservative configurable keyword matching and the app keeps manual controls as fallback.
 */
class GojekNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName.lowercase(Locale.ROOT)
        if (!pkg.contains("gojek")) return
        val extras = sbn.notification.extras
        val text = listOfNotNull(
            extras.getCharSequence("android.title")?.toString(),
            extras.getCharSequence("android.text")?.toString(),
            extras.getCharSequence("android.bigText")?.toString()
        ).joinToString(" ").lowercase(Locale.ROOT)
        if (text.isBlank()) return
        val p = getSharedPreferences("mototrack_data", MODE_PRIVATE)
        val acceptWords = (p.getString("order_accept_keywords", "order diterima,pesanan diterima,perjalanan dimulai") ?: "")
            .split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.length >= 5 }
        val finishWords = (p.getString("order_finish_keywords", "order selesai,pesanan selesai,perjalanan selesai") ?: "")
            .split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.length >= 5 }
        val status = TripStore.read(this).status
        if (status == "IDLE" && p.getBoolean("order_armed", false) && acceptWords.any { text.contains(it) }) {
            startService(Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_START_ORDER))
        } else if ((status == "RUNNING" || status == "PAUSED") && p.getBoolean("order_mode", false) && finishWords.any { text.contains(it) }) {
            startService(Intent(this, TrackingService::class.java).setAction(TrackingService.ACTION_FINISH_ORDER))
        }
    }
    companion object {
        fun settingsIntent(context: android.content.Context): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun component(context: android.content.Context) = ComponentName(context, GojekNotificationListener::class.java)
    }
}
