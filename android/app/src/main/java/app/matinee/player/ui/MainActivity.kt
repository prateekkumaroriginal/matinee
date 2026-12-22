package app.matinee.player.ui

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.matinee.player.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hosts the library and settings screens (src/library). */
class MainActivity : MatineeActivity("Matinee") {
    private var onAnswer: ((Boolean) -> Unit)? = null
    private val ask = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        onAnswer?.invoke(it.resultCode == Activity.RESULT_OK)
        onAnswer = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        current = this
        super.onCreate(savedInstanceState)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = Settings.theme == "Dark" || (Settings.theme != "Light" && night)
        setBarStyle(dark)
        // Shown for the moment before the first screen is drawn.
        window.setBackgroundDrawable(ColorDrawable(Color.parseColor(if (dark) "#0F1114" else "#F7F8F9")))
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    fun setBarStyle(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        enableEdgeToEdge(style, style)
    }

    fun share(uri: Uri, mimeType: String) {
        val send = Intent(Intent.ACTION_SEND).setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }

    /** Android shows its own confirmation before anything is removed. */
    fun delete(uri: Uri, done: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return done(false)
        onAnswer = done
        ask.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(contentResolver, listOf(uri)).intentSender).build())
    }

    /** Answers "done", "failed" or "cancelled". */
    fun rename(uri: Uri, name: String, done: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return done("failed")
        onAnswer = { allowed ->
            if (!allowed) done("cancelled")
            else lifecycleScope.launch {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
                val ok = withContext(Dispatchers.IO) {
                    runCatching { contentResolver.update(uri, values, null, null) > 0 }.getOrDefault(false)
                }
                done(if (ok) "done" else "failed")
            }
        }
        ask.launch(IntentSenderRequest.Builder(MediaStore.createWriteRequest(contentResolver, listOf(uri)).intentSender).build())
    }

    companion object {
        var current: MainActivity? = null
            private set
    }
}
