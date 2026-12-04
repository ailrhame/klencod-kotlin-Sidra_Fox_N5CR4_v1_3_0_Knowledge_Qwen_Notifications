package com.sidra.fox.data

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
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.sidra.fox.MainActivity

/** Sends occasional, non-romantic check-in notifications after a full day away from the app. */
object AbsenceCheckInScheduler {
    private const val PREFS = "sidra_absence_checkins"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_ACTIVE = "last_active_at"
    private const val CHANNEL_ID = "sidra_checkins_v1"
    private const val ACTION_CHECK_IN = "com.sidra.fox.action.ABSENCE_CHECK_IN"
    private const val REQUEST_CODE = 74120
    private const val NOTIFICATION_ID = 74120
    private const val INACTIVITY_MILLIS = 24L * 60L * 60L * 1000L

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(CHANNEL_ID, "رسائل تفقد Sidra Fox", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "رسالة ودية بعد مرور يوم كامل دون استخدام التطبيق"
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 180L, 100L, 180L)
            setSound(sound, audioAttributes)
        }
        manager.createNotificationChannel(channel)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) {
            cancelAlarm(context)
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } else {
            markAppForeground(context)
        }
    }

    /** Call when the app becomes visible: reset inactivity and cancel a pending check-in. */
    fun markAppForeground(context: Context) {
        val preferences = prefs(context)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return
        preferences.edit().putLong(KEY_LAST_ACTIVE, System.currentTimeMillis()).apply()
        cancelAlarm(context)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** Call when the app is no longer visible: start a fresh 24-hour inactivity window. */
    fun markAppBackground(context: Context) {
        val preferences = prefs(context)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return
        val now = System.currentTimeMillis()
        preferences.edit().putLong(KEY_LAST_ACTIVE, now).apply()
        scheduleAt(context, now + INACTIVITY_MILLIS)
    }

    fun restoreSchedule(context: Context) {
        val preferences = prefs(context)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return
        val lastActive = preferences.getLong(KEY_LAST_ACTIVE, System.currentTimeMillis())
        scheduleAt(context, maxOf(lastActive + INACTIVITY_MILLIS, System.currentTimeMillis() + 5_000L))
    }

    private fun scheduleAt(context: Context, triggerAt: Long) {
        val intent = Intent(context, AbsenceCheckInReceiver::class.java).setAction(ACTION_CHECK_IN)
        val pendingIntent = PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
    }

    private fun cancelAlarm(context: Context) {
        val intent = Intent(context, AbsenceCheckInReceiver::class.java).setAction(ACTION_CHECK_IN)
        val pendingIntent = PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pendingIntent)
        pendingIntent.cancel()
    }

    internal fun handleAlarm(context: Context) {
        val preferences = prefs(context)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return
        val lastActive = preferences.getLong(KEY_LAST_ACTIVE, System.currentTimeMillis())
        val now = System.currentTimeMillis()
        val nextAllowed = lastActive + INACTIVITY_MILLIS
        if (now < nextAllowed) {
            scheduleAt(context, nextAllowed)
            return
        }

        showCheckIn(context)
        // Continue at most once per additional 24 hours until the user returns.
        scheduleAt(context, now + INACTIVITY_MILLIS)
    }

    private fun showCheckIn(context: Context) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return
        }

        val messages = listOf(
            "مرحباً! مرّ يوم منذ آخر زيارة. يمكنك متابعة محادثاتك ومشاريعك متى شئت.",
            "تذكير لطيف من Sidra Fox: ما زالت أفكارك وملاحظاتك محفوظة، ويمكنك العودة إليها الآن.",
            "أهلاً بعودتك عندما تكون مستعداً. هل ترغب في متابعة ما بدأت به؟",
            "مرّ بعض الوقت منذ آخر استخدام. افتح Sidra Fox لمتابعة أسئلتك ومهامك."
        )
        val message = messages[(System.currentTimeMillis() / INACTIVITY_MILLIS % messages.size).toInt()]
        val openApp = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("رسالة من Sidra Fox")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}

class AbsenceCheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != "com.sidra.fox.action.ABSENCE_CHECK_IN") return
        AbsenceCheckInScheduler.handleAlarm(context)
    }
}
