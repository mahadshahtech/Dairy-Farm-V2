package com.dairyfarm.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dairyfarm.app.R
import com.dairyfarm.app.domain.LocalAlert

/**
 * Local (device) notifications for urgent farm alerts — no paid messaging service.
 */
object AlertNotifier {
    private const val CHANNEL_ID = "dairyfarm_care_alerts"
    private const val PREFS = "alert_notifier"
    private const val KEY_NOTIFIED = "notified_keys"
    private const val DISCLAIMER =
        "Operational reminder from farm records — not a veterinary diagnosis."

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Livestock care alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Operational reminders from farm records (not veterinary diagnoses)"
        }
        mgr.createNotificationChannel(channel)
    }

    fun notifyUrgent(context: Context, alerts: List<LocalAlert>) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val already = prefs.getStringSet(KEY_NOTIFIED, emptySet())?.toMutableSet() ?: mutableSetOf()
        val urgent = alerts.filter {
            it.severity == "URGENT" && it.status == "UNREAD" && it.alertKey !in already
        }
        if (urgent.isEmpty()) return
        val mgr = NotificationManagerCompat.from(context)
        urgent.take(5).forEach { alert ->
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(alert.title)
                .setContentText(alert.message)
                .setStyle(
                    NotificationCompat.BigTextStyle().bigText("${alert.message}\n$DISCLAIMER"),
                )
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            runCatching { mgr.notify(alert.alertKey.hashCode(), notification) }
            already.add(alert.alertKey)
        }
        while (already.size > 200) {
            already.remove(already.first())
        }
        prefs.edit().putStringSet(KEY_NOTIFIED, already).apply()
    }
}
