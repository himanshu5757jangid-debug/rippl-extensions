package com.rippl

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities

class PixelDrainDirectExtractor : ExtractorApi() {
    override val name = "PixelDrain"
    override val mainUrl = "https://pixeldrain.com"
    override val requiresReferer = false

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val fileId = Regex("""pixeldrain\.(?:com|dev|net)/(?:u|api/file)/([A-Za-z0-9_-]+)""")
            .find(url)
            ?.groupValues
            ?.getOrNull(1)
            ?: return

        val directStreamUrl = "$mainUrl/api/file/$fileId?download"
        callback.invoke(
            ExtractorLink(
                source = name,
                name = "PixelDrain Direct",
                url = directStreamUrl,
                referer = "$mainUrl/",
                quality = Qualities.P1080.value,
                type = ExtractorLinkType.VIDEO
            )
        )
    }
}
