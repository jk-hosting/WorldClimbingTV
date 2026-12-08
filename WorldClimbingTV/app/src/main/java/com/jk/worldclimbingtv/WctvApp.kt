package com.jk.worldclimbingtv

import android.app.Application
import android.content.Context
import android.net.http.HttpResponseCache
import com.jk.worldclimbingtv.data.CalendarRepository
import com.jk.worldclimbingtv.data.ResumeStore
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import java.io.File

class WctvApp : Application() {

    lateinit var calendar: CalendarRepository
        private set
    lateinit var resume: ResumeStore
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CrashLog.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // SmartTube engine: must run before any MediaServiceCore call (SmartTube's SplashPresenter
        // does the same as its first step). A failure here must not stop the app from opening.
        runCatching { GlobalPreferences.instance(this) }
            .onFailure { CrashLog.write(this, "Engine init failed (app kept running)", it) }
        // Optional YouTube sign-in: loads a saved account before the first video is fetched.
        com.jk.worldclimbingtv.playback.YouTubeSignIn.init()
        // Disk cache for thumbnails (HttpURLConnection honours it).
        runCatching { HttpResponseCache.install(File(cacheDir, "http"), 64L * 1024 * 1024) }
        calendar = CalendarRepository(this)
        resume = ResumeStore(this)
    }

    companion object {
        lateinit var instance: WctvApp
            private set
    }
}
