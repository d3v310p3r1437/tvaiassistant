package com.example.family

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.TvAssistantApp
import com.example.companion.PrefsStore

/**
 * Wakes the app for the next reminder so it can show a notification even when the assistant is not
 * open. Uses an inexact alarm (no special permission), so it can be a few minutes late. Whether
 * notifications show at all depends on the TV: Google TV shows them, some older Android TVs do not.
 */
object ReminderAlarms {
    private const val CHANNEL = "reminders"
    const val ACTION_FIRE = "com.example.family.REMINDER"

    fun scheduleNext(context: Context, reminders: List<Reminder>) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context)
        val next = reminders.minOfOrNull { it.atMillis }
        if (next == null) {
            am.cancel(pi)
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun notify(context: Context, reminder: Reminder) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Сануулга", NotificationManager.IMPORTANCE_HIGH))
        }
        // A show reminder opens that channel's TV app through the assistant when tapped.
        val target = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        reminder.channelId?.let { target.setAction(Intent.ACTION_VIEW).setData(com.example.service.HomeScreenChannel.watchUri(it)) }
        val open = PendingIntent.getActivity(
            context, reminder.id.hashCode(), target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(com.example.R.drawable.ic_stat_tsuurai)
            .setContentTitle("Сануулга ${reminder.timeText}")
            .setContentText(reminder.text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(reminder.id.hashCode(), notification)
        } catch (e: SecurityException) {
            // Notification permission was turned off.
        }
    }
}

/** Fires for reminders and after a reboot or app update (alarms do not survive those). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = ReminderStore(PrefsStore(context, "tv_family"))
        if (intent.action == ReminderAlarms.ACTION_FIRE && !TvAssistantApp.isUiVisible) {
            // While the assistant is on screen it speaks reminders itself.
            store.takeDue().forEach { ReminderAlarms.notify(context, it) }
        }
        ReminderAlarms.scheduleNext(context, store.all())
    }
}
