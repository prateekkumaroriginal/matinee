package app.replayer.player

import android.app.Application
import app.replayer.player.data.History
import app.replayer.player.data.Library
import app.replayer.player.data.Settings
import app.replayer.player.playback.Playback

class ReplayerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        History.init(this)
        Library.init(this)
        Playback.init(this)
    }
}
