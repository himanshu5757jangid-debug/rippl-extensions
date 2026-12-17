package com.lagradost.cloudstream3.plugins

import android.content.Context
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.extractorApis

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
annotation class CloudstreamPlugin

abstract class Plugin {
    var openSettings: ((Context) -> Unit)? = null

    open fun load(context: Context) {
        load()
    }

    open fun load() {}

    open fun beforeUnload() {}

    fun registerMainAPI(api: MainAPI) {
        APIHolder.apis.removeAll { it.name == api.name }
        APIHolder.apis.add(api)
    }

    fun registerExtractorAPI(extractor: ExtractorApi) {
        extractorApis.removeAll { it.name == extractor.name }
        extractorApis.add(0, extractor)
    }

    fun registerExtractorAPI(extractor: Any) {
        if (extractor is ExtractorApi) {
            registerExtractorAPI(extractor)
        }
    }

    abstract class Loader {
        abstract fun registerMainAPI(api: MainAPI)
        abstract fun registerExtractorAPI(extractor: ExtractorApi)
    }
}

abstract class BasePlugin : Plugin()
