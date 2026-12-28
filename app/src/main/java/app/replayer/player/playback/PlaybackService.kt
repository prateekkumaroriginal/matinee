package app.replayer.player.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.replayer.player.data.Settings
import app.replayer.player.ui.player.PlayerActivity

/** Keeps playback alive outside the player screen, and backs the notification, lock screen and headset buttons. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, PlayerActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, Playback.ensurePlayer()).setSessionActivity(open).build().also(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!(Settings.background && Playback.isPlaying)) Playback.shutdown()
    }

    fun use(player: Player) {
        session?.player = player
    }

    fun close() {
        session?.let {
            removeSession(it)
            it.release()
        }
        session = null
        stopSelf()
    }

    override fun onDestroy() {
        close()
        instance = null
        if (!Playback.screenAttached) Playback.shutdown()
        super.onDestroy()
    }

    companion object {
        var instance: PlaybackService? = null
            private set
    }
}
