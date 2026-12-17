package com.rippl

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class CynevaPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(CynevaProvider())
    }
}
