package org.fot.psalter.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import org.fot.psalter.MainActivity
import org.fot.psalter.R
import org.fot.psalter.data.LAST_LOCAL_YEAR
import org.fot.psalter.data.LocalStateStore
import org.fot.psalter.domain.CalendarEngine
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal object DailyReminder {
    const val ACTION = "org.fot.psalter.action.DAILY_REMINDER"
    private const val CHANNEL = "daily_reading"
    private const val REQUEST_CODE = 143
    private const val NOTIFICATION_ID = 144
    private const val ALARM_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.reminder_channel_description) },
        )
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun schedule(context: Context, replace: Boolean = false) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, DailyReminderReceiver::class.java).setAction(ACTION)
        val existing = PendingIntent.getBroadcast(context, REQUEST_CODE, intent, ALARM_FLAGS or PendingIntent.FLAG_NO_CREATE)
        val state = LocalStateStore(context).load()
        val now = ZonedDateTime.now()
        val enabled = state.reminder.enabled && state.activeGroup != null && now.year <= LAST_LOCAL_YEAR && canNotify(context)
        if (!enabled || replace) existing?.let {
            alarm.cancel(it)
            it.cancel()
        }
        if (!enabled || (existing != null && !replace)) return
        val time = LocalTime.of(state.reminder.hour, state.reminder.minute)
        val next = nextReminderTime(now, time)
        val pending = PendingIntent.getBroadcast(context, REQUEST_CODE, intent, ALARM_FLAGS)
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pending)
    }

    fun notifyIfReading(context: Context) {
        val state = LocalStateStore(context).load()
        if (!state.reminder.enabled || !canNotify(context)) return
        val group = state.activeGroup ?: return
        val today = LocalDate.now()
        if (today.year !in group.baseYear..LAST_LOCAL_YEAR) return
        val offset = CalendarEngine.offsetForYear(group.baseYear, group.startOffset, today.year)
        val kathisma = CalendarEngine.build(today.year, offset, group.readerNumber)[today.dayOfYear - 1].kathisma
        if (kathisma == 0) return

        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(context.getString(R.string.reminder_body, group.name, kathisma))
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }
}

class DailyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            DailyReminder.ACTION -> {
                DailyReminder.ensureChannel(context)
                DailyReminder.schedule(context, replace = true)
                DailyReminder.notifyIfReading(context)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                DailyReminder.ensureChannel(context)
                DailyReminder.schedule(context, replace = true)
            }
        }
    }
}
