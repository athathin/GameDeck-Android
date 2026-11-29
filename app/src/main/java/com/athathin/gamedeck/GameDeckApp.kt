package com.athathin.gamedeck

import android.app.Application
import com.athathin.gamedeck.data.AppSettings
import com.athathin.gamedeck.data.Background
import com.athathin.gamedeck.data.Notices

/** Set up once per start: the settings, the notice channels and the background checks. */
class GameDeckApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        Notices.createChannels(this)
        Background.schedule(this)
    }
}
