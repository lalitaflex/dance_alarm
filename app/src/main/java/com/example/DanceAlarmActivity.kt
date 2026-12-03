package com.example

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.theme.DanceAlarmTheme
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

data class PoseOverlayState(
    val normalizedPoints: Map<Int, Offset> = emptyMap(),
    val visibleJoints: Int = 0,
    val isMoving: Boolean = false
)

class DanceAlarmActivity : ComponentActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var vibrator: Vibrator? = null
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val isDismissing = AtomicBoolean(false)

    private var isTestMode = false
    private var usingFrontCamera = true
    private var lastPoints: Map<Int, Pair<Float, Float>> = emptyMap()

    private var danceProgress by mutableFloatStateOf(0f)
    private var statusMessage by mutableStateOf("WAKE UP & DANCE!")
    private var emergencyTapCount by mutableIntStateOf(0)
    private var overlayState by mutableStateOf(PoseOverlayState())
    private var cameraErrorMessage by mutableStateOf<String?>(null)

    private val poseDetector by lazy {
        val options = PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
        PoseDetection.getClient(options)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        isTestMode = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST_MODE, false)

        configureLockscreenWindow()
        hideSystemUI()
        AlarmScheduler.setRingingState(this, true)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                statusMessage = getString(R.string.status_nice_try)
            }
        })

        startLoudAlarm()
        startAlarmVibration()

        setContent {
            DanceAlarmTheme {
                DanceAlarmScreen(
                    progress = danceProgress,
                    statusMessage = statusMessage,
                    emergencyTapCount = emergencyTapCount,
                    overlayState = overlayState,
                    isTestMode = isTestMode,
                    cameraErrorMessage = cameraErrorMessage,
                    onStatusTapped = ::handleEmergencyTap,
                    onPreviewReady = ::bindCamera
                )
            }
        }
    }

    private fun configureLockscreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            keyguardManager?.requestDismissKeyguard(this, null)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun hideSystemUI() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun startLoudAlarm() {
        val manager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = manager
        forceMaxAlarmVolume()

        val customUriString = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SONG_URI)
        val candidateUris = buildList {
            if (!customUriString.isNullOrEmpty()) {
                add(Uri.parse(customUriString))
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let(::add)
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let(::add)
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let(::add)
        }

        for (uri in candidateUris) {
            val started = runCatching {
                val player = MediaPlayer().apply {
                    setDataSource(applicationContext, uri)
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = player
                true
            }.getOrDefault(false)
            if (started) break
        }
    }

    private fun forceMaxAlarmVolume() {
        val manager = audioManager ?: return
        runCatching {
            val maxVol = manager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            manager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
        }
    }

    private fun startAlarmVibration() {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator = vib
            val pattern = longArrayOf(0, 450, 350, 450, 550)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(pattern, 0)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            forceMaxAlarmVolume()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && !isDismissing.get() && danceProgress < 100f) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
            }
            hideSystemUI()
        }
    }

    private fun bindCamera(previewView: PreviewView) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val selector = when {
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> {
                        usingFrontCamera = true
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> {
                        usingFrontCamera = false
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    else -> {
                        cameraErrorMessage = getString(R.string.status_camera_error)
                        return@addListener
                    }
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val imageAnalyzer = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(cameraExecutor) { imageProxy ->
                            processCameraFrame(imageProxy)
                        }
                    }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, selector, preview, imageAnalyzer)
            }.onFailure {
                cameraErrorMessage = getString(R.string.status_camera_error)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @OptIn(ExperimentalGetImage::class)
    private fun processCameraFrame(imageProxy: ImageProxy) {
        if (isDismissing.get()) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image ?: run {
            imageProxy.close()
            return
        }
        val rotation = imageProxy.imageInfo.rotationDegrees
        val uprightWidth = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
        val uprightHeight = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height

        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
        poseDetector.process(inputImage)
            .addOnSuccessListener { pose ->
                evaluateDanceMovement(pose, uprightWidth.toFloat(), uprightHeight.toFloat())
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun evaluateDanceMovement(pose: Pose, frameWidth: Float, frameHeight: Float) {
        if (isDismissing.get()) return

        val trackedLandmarks = listOf(
            PoseLandmark.LEFT_WRIST,
            PoseLandmark.RIGHT_WRIST,
            PoseLandmark.LEFT_ELBOW,
            PoseLandmark.RIGHT_ELBOW,
            PoseLandmark.LEFT_SHOULDER,
            PoseLandmark.RIGHT_SHOULDER
        )

        val currentPoints = mutableMapOf<Int, Pair<Float, Float>>()
        val normalizedPoints = mutableMapOf<Int, Offset>()
        var totalMovement = 0f
        var visibleJoints = 0

        for (type in trackedLandmarks) {
            val landmark = pose.getPoseLandmark(type)
            if (landmark != null && landmark.inFrameLikelihood > 0.65f) {
                visibleJoints++
                val px = landmark.position.x
                val py = landmark.position.y
                currentPoints[type] = Pair(px, py)

                if (frameWidth > 0f && frameHeight > 0f) {
                    val rawNormX = (px / frameWidth).coerceIn(0f, 1f)
                    val normX = if (usingFrontCamera) 1f - rawNormX else rawNormX
                    val normY = (py / frameHeight).coerceIn(0f, 1f)
                    normalizedPoints[type] = Offset(normX, normY)
                }

                lastPoints[type]?.let { prev ->
                    totalMovement += hypot(px - prev.first, py - prev.second)
                }
            }
        }

        lastPoints = currentPoints
        val activelyMoving = visibleJoints >= 4 && totalMovement > 95f

        runOnUiThread {
            if (isDismissing.get()) return@runOnUiThread

            overlayState = PoseOverlayState(
                normalizedPoints = normalizedPoints,
                visibleJoints = visibleJoints,
                isMoving = activelyMoving
            )

            when {
                visibleJoints < 4 -> {
                    danceProgress = (danceProgress - 0.8f).coerceAtLeast(0f)
                    statusMessage = getString(R.string.status_step_back)
                }
                activelyMoving -> {
                    danceProgress = (danceProgress + 1.2f).coerceAtMost(100f)
                    statusMessage = getString(R.string.status_keep_dancing, danceProgress.toInt())
                }
                else -> {
                    danceProgress = (danceProgress - 0.5f).coerceAtLeast(0f)
                    statusMessage = getString(R.string.status_dont_stop, danceProgress.toInt())
                }
            }

            if (danceProgress >= 100f) {
                dismissAlarm()
            }
        }
    }

    private fun handleEmergencyTap() {
        emergencyTapCount++
        if (emergencyTapCount >= EMERGENCY_TAP_TARGET) {
            dismissAlarm()
        }
    }

    override fun onPause() {
        super.onPause()
        if (!isDismissing.get() && !isTestMode && !isChangingConfigurations && danceProgress < 100f) {
            runCatching { startActivity(intent) }
        }
    }

    private fun dismissAlarm() {
        if (!isDismissing.compareAndSet(false, true)) return

        AlarmScheduler.markCompleted(this, isTestMode = isTestMode)
        runCatching {
            vibrator?.cancel()
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        finishAndRemoveTask()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isTestMode) {
            AlarmScheduler.markCompleted(this, isTestMode = true)
        }
        runCatching {
            vibrator?.cancel()
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        cameraExecutor.shutdown()
        runCatching { poseDetector.close() }
    }

    companion object {
        const val EMERGENCY_TAP_TARGET = 15
    }
}

@Composable
private fun DanceAlarmScreen(
    progress: Float,
    statusMessage: String,
    emergencyTapCount: Int,
    overlayState: PoseOverlayState,
    isTestMode: Boolean,
    cameraErrorMessage: String?,
    onStatusTapped: () -> Unit,
    onPreviewReady: (PreviewView) -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (progress / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 120),
        label = "danceProgress"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (cameraErrorMessage == null) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        post { onPreviewReady(this) }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            PoseSkeletonOverlay(
                overlayState = overlayState,
                activeColor = primaryColor,
                idleColor = tertiaryColor,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = cameraErrorMessage,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Top HUD bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(
                    1.dp,
                    if (overlayState.isMoving) primaryColor else secondaryColor
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.VolumeUp,
                        contentDescription = null,
                        tint = if (overlayState.isMoving) primaryColor else secondaryColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isTestMode) "TEST • MAX VOL" else "MAX VOLUME LOCK",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(
                    1.dp,
                    if (overlayState.visibleJoints >= 4) primaryColor else tertiaryColor
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.DirectionsRun,
                        contentDescription = null,
                        tint = if (overlayState.visibleJoints >= 4) primaryColor else tertiaryColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${overlayState.visibleJoints}/6 JOINTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        // Bottom Dance Progress HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.78f),
                            Color.Black.copy(alpha = 0.92f)
                        )
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val tapInteraction = remember { MutableInteractionSource() }
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = tapInteraction,
                        indication = null,
                        onClick = onStatusTapped
                    )
                    .padding(vertical = 8.dp)
                    .testTag("dance_status_text")
            )

            if (emergencyTapCount >= 8) {
                val remaining = (DanceAlarmActivity.EMERGENCY_TAP_TARGET - emergencyTapCount).coerceAtLeast(0)
                Text(
                    text = "Emergency override: $remaining taps left",
                    style = MaterialTheme.typography.labelMedium,
                    color = tertiaryColor
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DANCE METER",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.75f)
                )
                Text(
                    text = "${progress.toInt()}%",
                    style = MaterialTheme.typography.headlineMedium,
                    color = primaryColor,
                    modifier = Modifier.testTag("dance_progress_percent")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .testTag("dance_progress_bar")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .height(26.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.85f),
                                    primaryColor
                                )
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun PoseSkeletonOverlay(
    overlayState: PoseOverlayState,
    activeColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier
) {
    val connections = remember {
        listOf(
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
            PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
            PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
            PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST
        )
    }

    Canvas(modifier = modifier) {
        val points = overlayState.normalizedPoints
        if (points.isEmpty()) return@Canvas

        val strokeColor = if (overlayState.isMoving) activeColor else idleColor

        for ((startType, endType) in connections) {
            val startNorm = points[startType]
            val endNorm = points[endType]
            if (startNorm != null && endNorm != null) {
                drawLine(
                    color = strokeColor.copy(alpha = 0.85f),
                    start = Offset(startNorm.x * size.width, startNorm.y * size.height),
                    end = Offset(endNorm.x * size.width, endNorm.y * size.height),
                    strokeWidth = 8f,
                    cap = StrokeCap.Round
                )
            }
        }

        points.values.forEach { norm ->
            val center = Offset(norm.x * size.width, norm.y * size.height)
            drawCircle(
                color = strokeColor.copy(alpha = 0.3f),
                radius = 22f,
                center = center
            )
            drawCircle(
                color = strokeColor,
                radius = 10f,
                center = center
            )
        }
    }
}
