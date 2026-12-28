package app.replayer.player.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import app.replayer.player.data.Library
import app.replayer.player.data.Settings
import app.replayer.player.playback.Playback
import app.replayer.player.playback.Subtitles

enum class Access { None, Partial, Full }

class MainActivity : ComponentActivity() {
    private var access by mutableStateOf(Access.None)
    private var asked = false
    private var askedAt = 0L
    private var refusedBefore = false

    private val permissions = when {
        Build.VERSION.SDK_INT >= 34 ->
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        updateAccess()
        // Android stops showing the dialog after repeated refusals; the only way left is the settings page.
        // It doesn't say so, but an answer this quick didn't come from a person.
        val unanswered = !refusedBefore && !shouldShowRequestPermissionRationale(permissions[0]) &&
            (asked || SystemClock.elapsedRealtime() - askedAt < 1_000)
        if (access != Access.Full && unanswered) openAppSettings()
        asked = true
    }

    private fun requestAccess() {
        refusedBefore = shouldShowRequestPermissionRationale(permissions[0])
        askedAt = SystemClock.elapsedRealtime()
        askPermission.launch(permissions)
    }

    private var canReadAss by mutableStateOf(true)
    private val askAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) { updateAccess() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateAccess()
        setContent {
            val dark = isDarkTheme()
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(style, style)
            }
            ReplayerTheme(dark) {
                LibraryApp(access, onRequestAccess = ::requestAccess)
                if (access == Access.Full && !canReadAss && !Settings.askedForAss) AssDialog()
            }
        }
    }

    @Composable
    private fun AssDialog() = AlertDialog(
        onDismissRequest = { Settings.askedForAss = true },
        title = { Text("Load .ass subtitles automatically?") },
        text = { Text("Android treats .ass subtitle files as audio, so Replayer needs access to music and audio to find the ones next to your videos. It only opens subtitle files.") },
        confirmButton = {
            TextButton({
                Settings.askedForAss = true
                Subtitles.AUDIO_ACCESS?.let(askAudio::launch)
            }) { Text("Continue") }
        },
        dismissButton = { TextButton({ Settings.askedForAss = true }) { Text("Not now") } },
    )

    override fun onStart() {
        super.onStart()
        Playback.libraryVisible = true
    }

    override fun onStop() {
        super.onStop()
        Playback.libraryVisible = false
    }

    override fun onResume() {
        super.onResume()
        updateAccess()
    }

    private fun updateAccess() {
        fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        access = when {
            granted(permissions[0]) -> Access.Full
            permissions.size > 1 && granted(permissions[1]) -> Access.Partial
            else -> Access.None
        }
        canReadAss = Subtitles.AUDIO_ACCESS?.let(::granted) ?: true
        if (access != Access.None) Library.refresh()
    }
}

/** Android's page for this app, where permissions can be changed at any time. */
fun Context.openAppSettings() {
    // In a task of its own, or it would still be on top the next time the app is opened.
    startActivity(
        Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    Toast.makeText(this, "Tap Permissions to give access to your videos", Toast.LENGTH_LONG).show()
}
