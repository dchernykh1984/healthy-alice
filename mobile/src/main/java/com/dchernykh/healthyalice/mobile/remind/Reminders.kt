package com.dchernykh.healthyalice.mobile.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.dchernykh.healthyalice.core.memory.Memory
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.Notices
import com.dchernykh.healthyalice.mobile.assist.PhoneAssistant
import com.dchernykh.healthyalice.mobile.hear.Hearing
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId

/** Rings when a reminder's time comes, whether the app runs or not. */
class Reminders(
    private val app: AssistantApp,
) {
    private val alarms = app.getSystemService(AlarmManager::class.java)

    /** One alarm is enough: for the reminder that is next. */
    fun setAlarm(memory: Memory) {
        val intent = Intent(app, ReminderReceiver::class.java)
        val ring = PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        val next = memory.reminders.minOfOrNull { it.next }
        if (next == null) {
            alarms.cancel(ring)
            return
        }
        val atMs = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, ring)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, ring)
        }
    }

    /** Rings what is due, a reminder missed while the phone was off included, and waits for the next. */
    fun ring() {
        val now = LocalDateTime.now()
        val due = app.memory.memory.due(now)
        due.forEach { reminder ->
            val notification =
                Notices
                    .builder(app, Notices.REMINDER)
                    .setContentTitle(reminder.text)
                    .setStyle(NotificationCompat.BigTextStyle())
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setAutoCancel(true)
                    .build()
            Notices.show(app, Notices.REMINDER, notification, tag = "${reminder.id}")
            // A phone that is not asked to listen is not asked to talk either.
            if (app.settings.choices.value.listening) app.session.announce(reminder.text)
        }
        try {
            app.memory.change { it.afterRinging(due, now) }
        } catch (_: IOException) {
            // The phone is full. What has rung stays due, and rings again when the app starts next.
        }
        // Kept or not, what has rung is not waited for: an alarm for a moment that has passed goes off at once.
        setAlarm(app.memory.memory.afterRinging(due, now))
    }
}

/** The alarm itself, and everything after which the alarm is gone or points at another moment. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext as AssistantApp
        app.reminders.ring()
        val isNewStart =
            intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        // Android tells of a restart late: an owner who has opened the app before that has it listening already.
        val isDeaf = app.ears.hearing.value == Hearing.Off && app.settings.choices.value.hearsRoom
        if (isNewStart && isDeaf && !PhoneAssistant.isChosen(app)) Notices.askForTap(app)
    }
}
