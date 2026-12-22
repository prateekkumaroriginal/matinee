package app.matinee.player.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.VideoSize
import app.matinee.player.bridge.Bridge
import app.matinee.player.data.Settings
import app.matinee.player.playback.PlayItem
import app.matinee.player.playback.Playback
import app.matinee.player.playback.Subtitles
import app.matinee.player.ui.MatineeActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hosts the picture, with the React Native controls (src/player) on top of it. */
class PlayerActivity : MatineeActivity("MatineePlayer") {
    val video by lazy { VideoLayer(this) }
    private var controls: View? = null
    private var pickingSubtitle = false
    private var resumeAfterPicker = false

    /** What the current orientation was chosen for, so a manual turn lasts until that changes. */
    private var orientedFor: Pair<VideoSize, String>? = null

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickingSubtitle = false
        if (resumeAfterPicker) Playback.player?.play()
        if (uri != null) Playback.addSubtitle(uri)
    }

    private val canPip: Boolean by lazy { canFloat(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        current = this
        super.onCreate(savedInstanceState)
        val clear = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        hideSystemBars()
        if (Settings.brightness >= 0) applyBrightness(Settings.brightness)
        Playback.screen = video
        Playback.onChange = ::update
        openFrom(intent, fresh = savedInstanceState == null)
        update()
    }

    /**
     * React Native has one back button for the whole app, which the library listens to even while it is
     * behind this screen, so the player's is reported separately.
     */
    @Deprecated("Still how React Native delivers every kind of back press")
    override fun onBackPressed() {
        if (Bridge.ready) Bridge.playerBack() else finish()
    }

    /** React Native hands over its view here; the picture goes in behind it. */
    override fun setContentView(view: View?) {
        controls = view
        super.setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(video)
            addView(view)
        })
    }

    private fun update() {
        val keepOn = Playback.playWhenReady && Playback.error == null
        if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val target = Playback.videoSize to Settings.orientation
        if (target != orientedFor) {
            orientedFor = target
            applyOrientation(target.first)
        }
        updatePip()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFrom(intent, fresh = true)
    }

    private fun openFrom(intent: Intent, fresh: Boolean) {
        val queued = pending
        pending = null
        val uri: Uri? = intent.data ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        when {
            queued != null -> Playback.open(queued.first, queued.second)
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
        if (isFinishing) {
            Playback.screenAttached = false
            detach()
            if (Settings.background && Playback.playWhenReady && !Playback.ended) Playback.setVideoEnabled(false)
            else Playback.shutdown()
        }
        detach()
        super.onDestroy()
    }

    /** Unless a newer player screen has already taken over. */
    private fun detach() {
        if (current !== this) return
        current = null
        Playback.onChange = null
        Playback.screen = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }

    // ---- Picture in picture ----

    private fun pipParams(): PictureInPictureParams = PictureInPictureParams.Builder().apply {
        val size = Playback.videoSize
        if (size.width > 0 && size.height > 0) {
            // Android rejects shapes more extreme than this.
            val ratio = (size.width * size.pixelWidthHeightRatio / size.height).coerceIn(0.42f, 2.38f)
            setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
        }
        video.surfaceBounds().takeUnless { it.isEmpty }?.let(::setSourceRectHint)
        if (Build.VERSION.SDK_INT >= 31) {
            setAutoEnterEnabled(Settings.pipOnHome && Playback.isPlaying && !pickingSubtitle)
            setSeamlessResizeEnabled(true)
        }
    }.build()

    private fun updatePip() {
        if (canPip) runCatching { setPictureInPictureParams(pipParams()) }
    }

    fun enterPip() {
        runCatching { enterPictureInPictureMode(pipParams()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && canPip && Settings.pipOnHome && Playback.isPlaying && !pickingSubtitle) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        // Hidden from here rather than by React Native, which doesn't redraw while the activity is paused.
        controls?.visibility = if (isInPip) View.INVISIBLE else View.VISIBLE
        video.floating = isInPip
        // Leaving while already stopped means the window was dismissed, not expanded.
        if (!isInPip && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            Playback.pause()
            finish()
        }
    }

    // ---- Screen ----

    private fun applyOrientation(size: VideoSize) {
        requestedOrientation = when (Settings.orientation) {
            "AutoRotate" -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> when {
                size.width == 0 -> return
                size.width * size.pixelWidthHeightRatio >= size.height -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }
    }

    fun rotate() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    fun currentBrightness(): Float {
        val own = window.attributes.screenBrightness
        if (own >= 0) return own
        val system = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        return (system / 255f).coerceIn(0f, 1f)
    }

    fun changeBrightness(value: Float) {
        applyBrightness(value)
        Settings.brightness = value
    }

    private fun applyBrightness(value: Float) {
        window.attributes = window.attributes.apply { screenBrightness = value.coerceIn(0.01f, 1f) }
    }

    fun chooseSubtitle() {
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
        var current: PlayerActivity? = null
            private set

        // Handed over in memory: a folder can hold more videos than an Intent can carry.
        private var pending: Pair<List<PlayItem>, Int>? = null

        fun start(context: Context, items: List<PlayItem>, index: Int) {
            pending = items to index
            reopen(context)
        }

        fun reopen(context: Context) = context.startActivity(
            Intent(context, PlayerActivity::class.java).apply { if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )

        fun canFloat(context: Context) = context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
}
