package app.matinee.player.ui

import app.matinee.player.bridge.Bridge
import app.matinee.player.playback.Playback
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultReactActivityDelegate

/** A screen drawn by React Native. [component] is the name it is registered under in index.ts. */
abstract class MatineeActivity(private val component: String) : ReactActivity() {
    // Called from the superclass constructor, before [component] is set, hence the late lookup.
    override fun createReactActivityDelegate(): ReactActivityDelegate = object : DefaultReactActivityDelegate(this, "") {
        override fun getMainComponentName() = component

        // React Native tracks one activity at a time and throws when a different one pauses, which can
        // happen when the library and a floating or split-screen player are both on display.
        override fun onPause() {
            val active = currentReactContext?.currentActivity
            if (active == null || active === this@MatineeActivity) super.onPause()
        }
    }

    override fun onStart() {
        super.onStart()
        Bridge.screens++
        if (Playback.player != null) Bridge.progress()
    }

    override fun onStop() {
        Bridge.screens--
        super.onStop()
    }
}
