package app.replayer.player.ui.player

import android.app.ActivityOptions
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.VideoSize
import app.replayer.player.data.Orientation
import app.replayer.player.data.Settings
import app.replayer.player.playback.PlayItem
import app.replayer.player.playback.Playback
import app.replayer.player.playback.Subtitles
import app.replayer.player.playback.showVideo
import app.replayer.player.ui.ReplayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {
    private var inPip by mutableStateOf(false)
    private var pickingSubtitle by mutableStateOf(false)
    private var resumeAfterPicker = false
    private var navigationButtons = false
    private var pictureShown = false

    /** Where the picture is on screen, so the shrink-to-window animation starts from it. */
    private val videoBounds = Rect()

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickingSubtitle = false
        if (resumeAfterPicker) Playback.player?.play()
        if (uri != null) Playback.addSubtitle(uri)
    }

    private val canPip: Boolean by lazy {
        packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        owner = this
        val clear = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        applySystemBars()
        // Turning the screen with an animation would hide the first half second of the video.
        window.attributes = window.attributes.apply { rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT }
        if (Settings.brightness >= 0) setBrightness(Settings.brightness)
        openFrom(intent, fresh = savedInstanceState == null)

        val size = Playback.expectedSize
        if (size == VideoSize.UNKNOWN) {
            setContentView(ComposeView(this).apply { setContent { Screen() } })
            return
        }
        // The controls take longer to set up than the video takes to start, so a bare picture goes first.
        val metrics = windowManager.currentSize()
        val (width, height) = pictureSize(Fit.Fit, size, metrics.x.toFloat(), metrics.y.toFloat())
        val picture = SurfaceView(this).apply { showVideo() }
        val layers = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(picture, FrameLayout.LayoutParams(width.roundToInt(), height.roundToInt(), Gravity.CENTER))
        }
        setContentView(layers)
        pictureShown = true
        // Two frames: one to draw it, one for it to reach the screen.
        picture.postOnAnimation {
            picture.postOnAnimation { layers.addView(ComposeView(this).apply { setContent { Screen() } }) }
        }
    }

    @Composable
    private fun Screen() {
        ReplayerTheme(dark = true) {
            LaunchedEffect(Playback.playWhenReady, Playback.error) {
                val keepOn = Playback.playWhenReady && Playback.error == null
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            LaunchedEffect(Playback.videoSize, Settings.orientation) {
                // Android keeps the previous screen up while it turns, so let the picture appear first.
                if (!pictureShown) repeat(2) { withFrameNanos { } }
                pictureShown = true
                applyOrientation(Playback.videoSize)
            }
            LaunchedEffect(Playback.videoSize, Playback.isPlaying, Settings.pipOnHome, pickingSubtitle) { updatePip() }
            PlayerScreen(
                inPip = inPip,
                onBack = ::finish,
                onRotate = ::rotate,
                onPip = if (canPip) ::enterPip else null,
                onPickSubtitle = ::chooseSubtitle,
                onVideoBounds = videoBounds::set,
                brightness = ::currentBrightness,
                onBrightness = { setBrightness(it); Settings.brightness = it },
                onNavigationButtons = { navigationButtons = it; applySystemBars() },
            )
        }
    }

    private fun WindowManager.currentSize(): Point =
        if (Build.VERSION.SDK_INT >= 30) currentWindowMetrics.bounds.run { Point(width(), height()) }
        else @Suppress("DEPRECATION") Point().also(defaultDisplay::getRealSize)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        owner = this
        setIntent(intent)
        openFrom(intent, fresh = true)
    }

    private fun openFrom(intent: Intent, fresh: Boolean) {
        val uri: Uri? = intent.data ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        when {
            uri != null && (fresh || Playback.current == null) -> lifecycleScope.launch {
                val title = intent.getStringExtra("title")
                    ?: withContext(Dispatchers.IO) { Subtitles.displayName(this@PlayerActivity, uri) }.substringBeforeLast('.')
                Playback.open(listOf(PlayItem(uri.toString(), title)), 0)
            }
            Playback.current == null -> finish()
        }
    }

    // ---- Coming and going ----

    override fun onStart() {
        super.onStart()
        Playback.screenAttached = true
        if (Playback.player != null) Playback.ensureService()
        if (Playback.soundOnly) Playback.setVideoEnabled(true)
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing) return
        if (pickingSubtitle) return
        if (Settings.background && Playback.playWhenReady) {
            Playback.setVideoEnabled(false)
        } else {
            Playback.pause()
        }
    }

    override fun onDestroy() {
        // Another screen may have taken over the player before Android got around to closing this one.
        if (isFinishing && owner === this) {
            owner = null
            Playback.screenAttached = false
            if (Settings.background && Playback.playWhenReady && !Playback.ended) Playback.setVideoEnabled(false)
            else Playback.shutdown()
        }
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    private fun applySystemBars() = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (navigationButtons) {
            hide(WindowInsetsCompat.Type.statusBars())
            show(WindowInsetsCompat.Type.navigationBars())
        } else {
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // ---- Picture in picture ----

    private fun pipParams(): PictureInPictureParams = PictureInPictureParams.Builder().apply {
        val size = Playback.videoSize
        if (size.width > 0 && size.height > 0) {
            // Android rejects shapes more extreme than this.
            val ratio = (size.width * size.pixelWidthHeightRatio / size.height).coerceIn(0.42f, 2.38f)
            setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        }
        if (!videoBounds.isEmpty) setSourceRectHint(Rect(videoBounds))
        if (Build.VERSION.SDK_INT >= 31) {
            setAutoEnterEnabled(Settings.pipOnHome && Playback.isPlaying && !pickingSubtitle)
            setSeamlessResizeEnabled(true)
        }
    }.build()

    private fun updatePip() {
        if (canPip) runCatching { setPictureInPictureParams(pipParams()) }
    }

    private fun enterPip() {
        runCatching { enterPictureInPictureMode(pipParams()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && canPip && Settings.pipOnHome && Playback.isPlaying && !pickingSubtitle) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        inPip = isInPip
        // Leaving while already stopped means the window was dismissed, not expanded.
        if (!isInPip && owner === this && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            Playback.pause()
            finish()
        }
    }

    // ---- Screen ----

    private fun applyOrientation(size: VideoSize) {
        requestedOrientation = when (Settings.orientation) {
            Orientation.AutoRotate -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            Orientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            Orientation.MatchVideo -> when {
                size.width == 0 -> return
                size.width * size.pixelWidthHeightRatio >= size.height -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }
    }

    private fun rotate() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private fun currentBrightness(): Float {
        val own = window.attributes.screenBrightness
        if (own >= 0) return own
        val system = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        return (system / 255f).coerceIn(0f, 1f)
    }

    private fun setBrightness(value: Float) {
        window.attributes = window.attributes.apply { screenBrightness = value.coerceIn(0.01f, 1f) }
    }

    private fun chooseSubtitle() {
        resumeAfterPicker = Playback.playWhenReady
        pickingSubtitle = true
        updatePip()
        Playback.pause()
        // Most phones don't register a type for subtitle files, so filtering here would hide them.
        pickSubtitle.launch(arrayOf("*/*"))
    }

    /** Keyboards, TV remotes and Chromebooks. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val step = Settings.seekStepSec * 1000L
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K -> Playback.togglePlay()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_J -> Playback.seekBy(-step)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_L -> Playback.seekBy(step)
            KeyEvent.KEYCODE_M -> Playback.toggleMute()
            KeyEvent.KEYCODE_N -> Playback.next()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    companion object {
        /** The screen that decides when the player stops. */
        private var owner: PlayerActivity? = null

        fun start(context: Context, items: List<PlayItem>, index: Int) {
            // Before the screen exists, so the video loads while Android is still opening it.
            Playback.open(items, index)
            val instantly = ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
            launch(context, instantly)
        }

        fun reopen(context: Context) = launch(context, null)

        private fun launch(context: Context, options: Bundle?) {
            // Android leaves the screen black when a floating window is reused for this, so start afresh.
            owner?.let { if (it.isInPictureInPictureMode) it.finish() }
            owner = null
            context.startActivity(Intent(context, PlayerActivity::class.java), options)
        }

        fun playSoundOnly(item: PlayItem) {
            Playback.open(listOf(item), 0)
            Playback.setVideoEnabled(false)
        }
    }
}
