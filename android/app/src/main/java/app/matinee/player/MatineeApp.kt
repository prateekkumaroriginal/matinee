package app.matinee.player

import android.app.Application
import app.matinee.player.bridge.MatineePackage
import app.matinee.player.data.History
import app.matinee.player.data.Library
import app.matinee.player.data.Settings
import app.matinee.player.playback.Playback
import com.facebook.react.PackageList
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost

class MatineeApp : Application(), ReactApplication {
    override val reactHost: ReactHost by lazy {
        getDefaultReactHost(applicationContext, PackageList(this).packages.apply { add(MatineePackage()) })
    }

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        History.init(this)
        Library.init(this)
        Playback.init(this)
        loadReactNative(this)
    }
}
