package com.matterx.moleculebench.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.matterx.moleculebench.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
