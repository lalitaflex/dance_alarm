package com.example

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PermissionStatus(
    val hasCamera: Boolean = false,
    val hasOverlay: Boolean = false,
    val hasExactAlarm: Boolean = true,
    val hasAccessibility: Boolean = false,
    val hasNotifications: Boolean = true
) {
    val coreGuardsCount: Int
        get() = listOf(hasCamera, hasOverlay, hasExactAlarm, hasAccessibility).count { it }

    val allCoreGuardsReady: Boolean
        get() = hasCamera && hasOverlay && hasExactAlarm && hasAccessibility
}

data class MainUiState(
    val selectedHour: Int = 7,
    val selectedMinute: Int = 0,
    val isAlarmActive: Boolean = false,
    val scheduledHour: Int = 7,
    val scheduledMinute: Int = 0,
    val triggerAtMillis: Long = 0L,
    val songUri: String? = null,
    val songName: String? = null,
    val permissions: PermissionStatus = PermissionStatus(),
    val showTimePickerDialog: Boolean = false,
    val showAccessibilityDialog: Boolean = false,
    val setupGuideExpanded: Boolean = false,
    val snackbarMessage: String? = null
)

class MainViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var initializedFromPrefs = false

    fun refreshState(context: Context) {
        val saved = AlarmScheduler.getSavedState(context)
        val perms = readPermissionStatus(context)

        _uiState.update { current ->
            val hour = if (!initializedFromPrefs || saved.isActive) saved.hour else current.selectedHour
            val minute = if (!initializedFromPrefs || saved.isActive) saved.minute else current.selectedMinute
            initializedFromPrefs = true

            current.copy(
                selectedHour = hour,
                selectedMinute = minute,
                isAlarmActive = saved.isActive,
                scheduledHour = saved.hour,
                scheduledMinute = saved.minute,
                triggerAtMillis = saved.triggerAtMillis,
                songUri = saved.songUri,
                songName = saved.songName,
                permissions = perms
            )
        }
    }

    fun setTime(hour: Int, minute: Int) {
        _uiState.update {
            it.copy(
                selectedHour = hour.coerceIn(0, 23),
                selectedMinute = minute.coerceIn(0, 59)
            )
        }
    }

    fun adjustHour(delta: Int) {
        _uiState.update {
            val next = (it.selectedHour + delta + 24) % 24
            it.copy(selectedHour = next)
        }
    }

    fun adjustMinute(delta: Int) {
        _uiState.update {
            val totalMinutes = (it.selectedHour * 60 + it.selectedMinute + delta + 1440) % 1440
            it.copy(
                selectedHour = totalMinutes / 60,
                selectedMinute = totalMinutes % 60
            )
        }
    }

    fun setQuickInOneMinute() {
        val cal = Calendar.getInstance().apply {
            add(Calendar.MINUTE, 1)
        }
        setTime(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    fun onSongSelected(context: Context, uriString: String, displayName: String?) {
        AlarmScheduler.saveSong(context, uriString, displayName)
        _uiState.update {
            it.copy(
                songUri = uriString,
                songName = displayName ?: "Custom Dance Track",
                snackbarMessage = "Dance track saved!"
            )
        }
    }

    fun clearSong(context: Context) {
        AlarmScheduler.saveSong(context, null, null)
        _uiState.update {
            it.copy(
                songUri = null,
                songName = null,
                snackbarMessage = "Reset to default alarm sound"
            )
        }
    }

    fun scheduleAlarm(context: Context) {
        val state = _uiState.value
        val triggerAt = AlarmScheduler.saveAndSchedule(
            context = context,
            hour = state.selectedHour,
            minute = state.selectedMinute,
            songUri = state.songUri,
            songName = state.songName
        )
        val formatted = format24Hour(state.selectedHour, state.selectedMinute)
        _uiState.update {
            it.copy(
                isAlarmActive = true,
                scheduledHour = state.selectedHour,
                scheduledMinute = state.selectedMinute,
                triggerAtMillis = triggerAt,
                showAccessibilityDialog = false,
                snackbarMessage = "Dance Alarm locked in for $formatted!"
            )
        }
    }

    fun cancelAlarm(context: Context) {
        AlarmScheduler.cancelAlarm(context)
        _uiState.update {
            it.copy(
                isAlarmActive = false,
                triggerAtMillis = 0L,
                snackbarMessage = "Alarm cancelled"
            )
        }
    }

    fun setTimePickerDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showTimePickerDialog = visible) }
    }

    fun setAccessibilityDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showAccessibilityDialog = visible) }
    }

    fun toggleSetupGuide() {
        _uiState.update { it.copy(setupGuideExpanded = !it.setupGuideExpanded) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun readPermissionStatus(context: Context): PermissionStatus {
        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val hasOverlay = Settings.canDrawOverlays(context)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val hasExactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        val hasAccessibility = isAccessibilityServiceEnabled(context)

        val hasNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        return PermissionStatus(
            hasCamera = hasCamera,
            hasOverlay = hasOverlay,
            hasExactAlarm = hasExactAlarm,
            hasAccessibility = hasAccessibility,
            hasNotifications = hasNotifications
        )
    }

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val pkg = context.packageName
        val fullName = "$pkg/${AlarmGuardAccessibilityService::class.java.canonicalName}"
        val shortName = "$pkg/.${AlarmGuardAccessibilityService::class.java.simpleName}"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return enabledServices.split(':').any {
            it.equals(fullName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
        }
    }

    companion object {
        fun format24Hour(hour: Int, minute: Int): String {
            return String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
        }

        fun formatCountdown(triggerAtMillis: Long, nowMillis: Long): String {
            val diff = (triggerAtMillis - nowMillis).coerceAtLeast(0L)
            val totalMinutes = ((diff + 59_999L) / 60_000L).toInt()
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            return when {
                totalMinutes <= 1 -> "Rings in less than 1 min"
                hours == 0 -> "Rings in ${minutes}m"
                minutes == 0 -> "Rings in ${hours}h"
                else -> "Rings in ${hours}h ${minutes}m"
            }
        }
    }
}
