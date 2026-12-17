package com.rippl

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class CineHDPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(CineHDProvider())
        registerExtractorAPI(CineHDPixelDrainExtractor())
    }
}
