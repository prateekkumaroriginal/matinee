package app.matinee.player

import android.app.Application
import app.matinee.player.data.History
import app.matinee.player.data.Library
import app.matinee.player.data.Settings
import app.matinee.player.playback.Playback

class MatineeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        History.init(this)
        Library.init(this)
        Playback.init(this)
    }
}
