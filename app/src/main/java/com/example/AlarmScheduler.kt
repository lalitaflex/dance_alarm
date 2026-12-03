package com.example

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import java.util.Calendar

data class SavedAlarmState(
    val isActive: Boolean,
    val hour: Int,
    val minute: Int,
    val songUri: String?,
    val songName: String?,
    val isRinging: Boolean,
    val triggerAtMillis: Long
)

object AlarmScheduler {

    const val EXTRA_ALARM_SONG_URI = "ALARM_SONG_URI"
    const val EXTRA_IS_TEST_MODE = "IS_TEST_MODE"
    const val NOTIFICATION_CHANNEL_ID = "dance_alarm_channel"
    const val ALARM_NOTIFICATION_ID = 2001

    private const val PREFS_NAME = "DanceAlarmPrefs"
    private const val KEY_ACTIVE = "alarm_active"
    private const val KEY_RINGING = "currently_ringing"
    private const val KEY_HOUR = "alarm_hour"
    private const val KEY_MINUTE = "alarm_minute"
    private const val KEY_SONG_URI = "song_uri"
    private const val KEY_SONG_NAME = "song_name"
    private const val KEY_TRIGGER_AT = "alarm_trigger_at"
    private const val ALARM_REQUEST_CODE = 1001

    private fun getPrefs(context: Context): SharedPreferences {
        val storageContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.applicationContext.createDeviceProtectedStorageContext()
        } else {
            context.applicationContext
        }
        return storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun saveSong(context: Context, songUri: String?, songName: String?) {
        getPrefs(context)
            .edit()
            .putString(KEY_SONG_URI, songUri)
            .putString(KEY_SONG_NAME, songName)
            .apply()
    }

    fun saveAndSchedule(
        context: Context,
        hour: Int,
        minute: Int,
        songUri: String?,
        songName: String?
    ): Long {
        val triggerAtMillis = computeNextTriggerMillis(hour, minute)
        getPrefs(context)
            .edit()
            .putBoolean(KEY_ACTIVE, true)
            .putInt(KEY_HOUR, hour)
            .putInt(KEY_MINUTE, minute)
            .putString(KEY_SONG_URI, songUri)
            .putString(KEY_SONG_NAME, songName)
            .putLong(KEY_TRIGGER_AT, triggerAtMillis)
            .apply()

        scheduleAlarm(context, triggerAtMillis, songUri)
        return triggerAtMillis
    }

    fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)

        getPrefs(context)
            .edit()
            .putBoolean(KEY_ACTIVE, false)
            .putBoolean(KEY_RINGING, false)
            .putLong(KEY_TRIGGER_AT, 0L)
            .apply()

        cancelAlarmNotification(context)
    }

    fun setRingingState(context: Context, isRinging: Boolean) {
        getPrefs(context)
            .edit()
            .putBoolean(KEY_RINGING, isRinging)
            .apply()
    }

    fun isRinging(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_RINGING, false)
    }

    fun markCompleted(context: Context, isTestMode: Boolean = false) {
        val editor = getPrefs(context).edit().putBoolean(KEY_RINGING, false)
        if (!isTestMode) {
            editor.putBoolean(KEY_ACTIVE, false)
            editor.putLong(KEY_TRIGGER_AT, 0L)
        }
        editor.apply()
        cancelAlarmNotification(context)
    }

    fun restoreIfActive(context: Context) {
        val prefs = getPrefs(context)
        val wasRinging = prefs.getBoolean(KEY_RINGING, false)
        val songUri = prefs.getString(KEY_SONG_URI, null)

        if (wasRinging) {
            launchAlarmActivity(context, songUri)
            return
        }

        if (!prefs.getBoolean(KEY_ACTIVE, false)) return

        val hour = prefs.getInt(KEY_HOUR, 7)
        val minute = prefs.getInt(KEY_MINUTE, 0)
        val triggerAtMillis = computeNextTriggerMillis(hour, minute)
        prefs.edit().putLong(KEY_TRIGGER_AT, triggerAtMillis).apply()
        scheduleAlarm(context, triggerAtMillis, songUri)
    }

    fun getSavedState(context: Context): SavedAlarmState {
        val prefs = getPrefs(context)
        return SavedAlarmState(
            isActive = prefs.getBoolean(KEY_ACTIVE, false),
            hour = prefs.getInt(KEY_HOUR, 7),
            minute = prefs.getInt(KEY_MINUTE, 0),
            songUri = prefs.getString(KEY_SONG_URI, null),
            songName = prefs.getString(KEY_SONG_NAME, null),
            isRinging = prefs.getBoolean(KEY_RINGING, false),
            triggerAtMillis = prefs.getLong(KEY_TRIGGER_AT, 0L)
        )
    }

    fun computeNextTriggerMillis(hour: Int, minute: Int): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return calendar.timeInMillis
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                    setSound(null, null)
                    enableVibration(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun cancelAlarmNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(ALARM_NOTIFICATION_ID)
    }

    fun launchAlarmActivity(context: Context, songUri: String?) {
        val alarmIntent = Intent(context, DanceAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
            )
            putExtra(EXTRA_ALARM_SONG_URI, songUri)
        }
        runCatching { context.startActivity(alarmIntent) }
    }

    private fun scheduleAlarm(context: Context, triggerAtMillis: Long, songUri: String?) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val receiverIntent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_SONG_URI, songUri)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            receiverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = PendingIntent.getActivity(
            context,
            ALARM_REQUEST_CODE + 1,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
        try {
            alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }
}
