package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessAlarm
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.DanceAlarmTheme
import java.util.Locale
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AlarmScheduler.ensureNotificationChannel(this)

        setContent {
            DanceAlarmTheme {
                DanceAlarmApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DanceAlarmApp(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshState(context)
        nowMillis = System.currentTimeMillis()
    }

    LaunchedEffect(uiState.isAlarmActive, uiState.triggerAtMillis) {
        while (uiState.isAlarmActive) {
            nowMillis = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearSnackbar()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshState(context)
        if (!granted) {
            viewModel.showMessage("Camera permission is required for dance pose detection")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshState(context)
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = resolveDisplayName(context, uri)
            viewModel.onSongSelected(context, uri.toString(), displayName)
        }
    }

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        runCatching { context.startActivity(intent) }
    }

    fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { context.startActivity(intent) }
        }
    }

    fun openAccessibilitySettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    fun launchDanceTest() {
        if (!uiState.permissions.hasCamera) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        val intent = Intent(context, DanceAlarmActivity::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_ALARM_SONG_URI, uiState.songUri)
            putExtra(AlarmScheduler.EXTRA_IS_TEST_MODE, true)
        }
        context.startActivity(intent)
    }

    fun onSetAlarmClicked() {
        val perms = uiState.permissions
        when {
            !perms.hasCamera -> {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
            !perms.hasOverlay -> {
                viewModel.showMessage("Enable 'Display over other apps' so the alarm can wake your screen")
                openOverlaySettings()
            }
            !perms.hasExactAlarm -> {
                viewModel.showMessage("Allow 'Alarms & reminders' for exact wake-up timing")
                openExactAlarmSettings()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !perms.hasNotifications -> {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                viewModel.scheduleAlarm(context)
            }
            !perms.hasAccessibility -> {
                viewModel.setAccessibilityDialogVisible(true)
            }
            else -> {
                viewModel.scheduleAlarm(context)
            }
        }
    }

    val primaryGlow = MaterialTheme.colorScheme.primary
    val secondaryGlow = MaterialTheme.colorScheme.secondary

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryGlow.copy(alpha = 0.14f),
                                primaryGlow.copy(alpha = 0f)
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.08f),
                            radius = size.width * 0.75f
                        ),
                        radius = size.width * 0.75f,
                        center = Offset(size.width * 0.85f, size.height * 0.08f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                secondaryGlow.copy(alpha = 0.08f),
                                secondaryGlow.copy(alpha = 0f)
                            ),
                            center = Offset(size.width * 0.12f, size.height * 0.65f),
                            radius = size.width * 0.65f
                        ),
                        radius = size.width * 0.65f,
                        center = Offset(size.width * 0.12f, size.height * 0.65f)
                    )
                }
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    HeaderSection(isActive = uiState.isAlarmActive)

                    AnimatedVisibility(visible = uiState.isAlarmActive) {
                        ActiveAlarmBanner(
                            hour = uiState.scheduledHour,
                            minute = uiState.scheduledMinute,
                            countdownText = MainViewModel.formatCountdown(
                                uiState.triggerAtMillis,
                                nowMillis
                            ),
                            onCancel = { viewModel.cancelAlarm(context) }
                        )
                    }

                    TimeSelectorCard(
                        hour = uiState.selectedHour,
                        minute = uiState.selectedMinute,
                        onAdjustHour = viewModel::adjustHour,
                        onAdjustMinute = viewModel::adjustMinute,
                        onOpenDial = { viewModel.setTimePickerDialogVisible(true) },
                        onPresetSelected = { h, m -> viewModel.setTime(h, m) },
                        onOneMinutePreset = viewModel::setQuickInOneMinute
                    )

                    DanceTrackCard(
                        songName = uiState.songName,
                        hasCustomSong = !uiState.songUri.isNullOrEmpty(),
                        onPickSong = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        onClearSong = { viewModel.clearSong(context) }
                    )

                    ActionButtonsStack(
                        isAlarmActive = uiState.isAlarmActive,
                        onSetAlarm = ::onSetAlarmClicked,
                        onTestNow = ::launchDanceTest
                    )

                    AntiCheatReadinessCard(
                        permissions = uiState.permissions,
                        onRequestCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        onRequestOverlay = ::openOverlaySettings,
                        onRequestExactAlarm = ::openExactAlarmSettings,
                        onRequestAccessibility = ::openAccessibilitySettings
                    )

                    SetupGuideCard(
                        expanded = uiState.setupGuideExpanded,
                        onToggle = viewModel::toggleSetupGuide
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (uiState.showTimePickerDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = uiState.selectedHour,
            initialMinute = uiState.selectedMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { viewModel.setTimePickerDialogVisible(false) },
            title = {
                Text(
                    text = "Select Wake-Up Time",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setTime(timePickerState.hour, timePickerState.minute)
                        viewModel.setTimePickerDialogVisible(false)
                    },
                    modifier = Modifier.testTag("confirm_time_dialog_button")
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.setTimePickerDialogVisible(false) }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (uiState.showAccessibilityDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.setAccessibilityDialogVisible(false) },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = stringResource(R.string.cd_shield_icon),
                    tint = MaterialTheme.colorScheme.tertiary
                )
            },
            title = {
                Text(
                    text = "Enable Power Menu Guard?",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = "Turning on Dance Alarm in Accessibility Settings prevents opening the power menu or notification shade while the alarm is ringing. You can enable it now or schedule the alarm without it.",
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setAccessibilityDialogVisible(false)
                        openAccessibilitySettings()
                    },
                    modifier = Modifier.testTag("open_accessibility_dialog_button")
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.scheduleAlarm(context) },
                    modifier = Modifier.testTag("schedule_without_accessibility_button")
                ) {
                    Text("Schedule Anyway")
                }
            }
        )
    }
}

@Composable
private fun HeaderSection(isActive: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "eq")
    val bar1 by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "bar1"
    )
    val bar2 by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "bar2"
    )
    val bar3 by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse),
        label = "bar3"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        listOf(bar1, bar2, bar3).forEach { fraction ->
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height((18 * fraction).dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = CircleShape,
            color = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = BorderStroke(
                1.dp,
                if (isActive) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
        ) {
            Text(
                text = if (isActive) "ARMED" else "IDLE",
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ActiveAlarmBanner(
    hour: Int,
    minute: Int,
    countdownText: String,
    onCancel: () -> Unit
) {
    val formatted = MainViewModel.format24Hour(hour, minute)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_alarm_banner"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccessAlarm,
                    contentDescription = stringResource(R.string.cd_alarm_icon),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.status_alarm_active, formatted),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "$countdownText • Get ready to dance",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("cancel_alarm_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.AlarmOff,
                    contentDescription = stringResource(R.string.action_cancel_alarm),
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun TimeSelectorCard(
    hour: Int,
    minute: Int,
    onAdjustHour: (Int) -> Unit,
    onAdjustMinute: (Int) -> Unit,
    onOpenDial: () -> Unit,
    onPresetSelected: (Int, Int) -> Unit,
    onOneMinutePreset: () -> Unit
) {
    val amPm = if (hour < 12) "AM" else "PM"
    val hour12 = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "WAKE-UP TIME",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = onOpenDial,
                    modifier = Modifier.testTag("open_dial_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = stringResource(R.string.cd_toggle_dial),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clock Dial")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                TimeUnitStepper(
                    value = String.format(Locale.getDefault(), "%02d", hour),
                    label = "HRS",
                    incrementCd = stringResource(R.string.cd_increment_hour),
                    decrementCd = stringResource(R.string.cd_decrement_hour),
                    incTag = "hour_plus_button",
                    decTag = "hour_minus_button",
                    onIncrement = { onAdjustHour(1) },
                    onDecrement = { onAdjustHour(-1) }
                )

                Text(
                    text = ":",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )

                TimeUnitStepper(
                    value = String.format(Locale.getDefault(), "%02d", minute),
                    label = "MIN",
                    incrementCd = stringResource(R.string.cd_increment_minute),
                    decrementCd = stringResource(R.string.cd_decrement_minute),
                    incTag = "minute_plus_button",
                    decTag = "minute_minus_button",
                    onIncrement = { onAdjustMinute(1) },
                    onDecrement = { onAdjustMinute(-1) }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = String.format(Locale.getDefault(), "%d:%02d %s", hour12, minute, amPm),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val presets = listOf(
                    Triple("06:30", 6, 30),
                    Triple("07:00", 7, 0),
                    Triple("07:30", 7, 30),
                    Triple("08:00", 8, 0)
                )
                presets.forEach { (label, presetH, presetM) ->
                    val selected = hour == presetH && minute == presetM
                    FilterChip(
                        selected = selected,
                        onClick = { onPresetSelected(presetH, presetM) },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("preset_${presetH}_${presetM}")
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = onOneMinutePreset,
                    label = { Text("+1 min", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier.testTag("preset_plus_one_min")
                )
            }
        }
    }
}

@Composable
private fun TimeUnitStepper(
    value: String,
    label: String,
    incrementCd: String,
    decrementCd: String,
    incTag: String,
    decTag: String,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onIncrement,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .testTag(incTag)
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = incrementCd,
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        IconButton(
            onClick = onDecrement,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .testTag(decTag)
        ) {
            Icon(
                imageVector = Icons.Filled.Remove,
                contentDescription = decrementCd,
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DanceTrackCard(
    songName: String?,
    hasCustomSong: Boolean,
    onPickSong: () -> Unit,
    onClearSong: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPickSong)
            .testTag("pick_song_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(
            1.dp,
            if (hasCustomSong) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (hasCustomSong) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = stringResource(R.string.cd_music_icon),
                        tint = if (hasCustomSong) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.action_pick_song),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = songName ?: stringResource(R.string.action_default_alarm_sound),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasCustomSong) {
                IconButton(
                    onClick = onClearSong,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("clear_song_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_clear_song),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "Browse",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ActionButtonsStack(
    isAlarmActive: Boolean,
    onSetAlarm: () -> Unit,
    onTestNow: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onSetAlarm,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .testTag("set_alarm_button"),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Filled.AccessAlarm,
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(
                    if (isAlarmActive) R.string.action_update_alarm else R.string.action_set_alarm
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }

        OutlinedButton(
            onClick = onTestNow,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("test_dance_button"),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                contentColor = MaterialTheme.colorScheme.secondary
            )
        ) {
            Icon(
                imageVector = Icons.Filled.DirectionsRun,
                contentDescription = stringResource(R.string.cd_dance_icon),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.action_test_now),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun AntiCheatReadinessCard(
    permissions: PermissionStatus,
    onRequestCamera: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestExactAlarm: () -> Unit,
    onRequestAccessibility: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = stringResource(R.string.cd_shield_icon),
                        tint = if (permissions.allCoreGuardsReady) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.guard_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (permissions.allCoreGuardsReady) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                ) {
                    Text(
                        text = "${permissions.coreGuardsCount}/4 READY",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (permissions.allCoreGuardsReady) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            GuardRow(
                icon = Icons.Filled.Videocam,
                title = stringResource(R.string.guard_camera_title),
                subtitle = stringResource(R.string.guard_camera_desc),
                enabled = permissions.hasCamera,
                tag = "guard_camera_row",
                onClick = onRequestCamera
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            GuardRow(
                icon = Icons.Filled.Layers,
                title = stringResource(R.string.guard_overlay_title),
                subtitle = stringResource(R.string.guard_overlay_desc),
                enabled = permissions.hasOverlay,
                tag = "guard_overlay_row",
                onClick = onRequestOverlay
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            GuardRow(
                icon = Icons.Filled.AccessAlarm,
                title = stringResource(R.string.guard_exact_alarm_title),
                subtitle = stringResource(R.string.guard_exact_alarm_desc),
                enabled = permissions.hasExactAlarm,
                tag = "guard_exact_alarm_row",
                onClick = onRequestExactAlarm
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            GuardRow(
                icon = Icons.Filled.Shield,
                title = stringResource(R.string.guard_accessibility_title),
                subtitle = stringResource(R.string.guard_accessibility_desc),
                enabled = permissions.hasAccessibility,
                tag = "guard_accessibility_row",
                onClick = onRequestAccessibility
            )
        }
    }
}

@Composable
private fun GuardRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (enabled) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Enabled",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        } else {
            FilledTonalButton(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Enable", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SetupGuideCard(
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onToggle)
            .testTag("setup_guide_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.setup_guide_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = stringResource(R.string.cd_expand_guide),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "• Android 13–15 Restricted Settings: Open App Info → tap ⋮ (top right) → Allow restricted settings before toggling Accessibility.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "• Battery Optimization: Set Settings → Apps → Dance Alarm → Battery to Unrestricted so Android never kills the alarm overnight.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "• Emergency Override: If you are sick or in a pitch-black room, tap the status text 15 times on the dance screen to stop the alarm.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull()
}
