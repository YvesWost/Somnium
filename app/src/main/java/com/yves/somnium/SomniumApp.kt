package com.yves.somnium

import android.app.Application
import com.yves.somnium.audio.AmbientAssets

class SomniumApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The ambient bus decodes bundled recordings lazily; it needs an
        // application context that outlives any Activity or service instance.
        AmbientAssets.init(this)
    }
}