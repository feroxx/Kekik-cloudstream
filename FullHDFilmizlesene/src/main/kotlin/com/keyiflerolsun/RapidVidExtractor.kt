// ! Bu araç @keyiflerolsun tarafından | @KekikAkademi için yazılmıştır.

package com.keyiflerolsun

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.Charset

open class RapidVid : ExtractorApi() {
    override val name = "RapidVid"
    override val mainUrl = "https://rapidvid.org"
    override val requiresReferer = true

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val extRef = referer ?: ""
        val videoReq = app.get(url, referer = extRef).text

        val p8 = Regex("""window\._p8\s*=\s*['"]([^'"]+)['"]""", RegexOption.DOT_MATCHES_ALL)
            .find(videoReq)
            ?.groupValues
            ?.get(1)

        if (!p8.isNullOrBlank()) {
            val decode = decodeP8(p8)
            val data = JSONObject(decode)
            val cm = data.optString("cm")
            val tm = data.optString("tm")
            val ct = data.optJSONArray("ct")

            if (ct != null) {
                for (i in 0 until ct.length()) {
                    val caption = ct.getJSONObject(i)

                    val url = caption.optString("file")
                    val lang = caption.optString("label").trim()

                    if (url.isNotBlank()) {
                        subtitleCallback(
                            newSubtitleFile(
                                lang = lang,
                                url = url
                            )
                        )
                    }
                }
            }

            if (cm.isNotBlank()) {
                callback(
                    newExtractorLink(
                        source = this.name,
                        name = "Rapidvid - CM",
                        url = cm,
                        type = ExtractorLinkType.M3U8
                    )
                )
            }

            if (tm.isNotBlank() && tm != cm) {
                callback(
                    newExtractorLink(
                        source = this.name,
                        name = "Rapidvid - TM",
                        url = tm,
                        type = ExtractorLinkType.M3U8
                    )
                )
            }
        }
        else{
            val subtitleRegex = Regex(
                """"kind"\s*:\s*"captions"\s*,\s*"file"\s*:\s*"([^"]+)"\s*,\s*"label"\s*:\s*"([^"]+)""""
            )
            subtitleRegex.findAll(videoReq).forEach { match ->
                val subtitleUrl = match.groupValues[1]
                    .replace("\\/", "/")

                val subtitleLanguage = match.groupValues[2]
                    .replace("\\u0131", "ı")
                    .replace("\\u0130", "İ")
                    .replace("\\u00fc", "ü")
                    .replace("\\u00dc", "Ü")
                    .replace("\\u00e7", "ç")
                    .replace("\\u00c7", "Ç")
                    .replace("\\u00f6", "ö")
                    .replace("\\u00d6", "Ö")
                    .replace("\\u015f", "ş")
                    .replace("\\u015e", "Ş")
                    .replace("\\u011f", "ğ")
                    .replace("\\u011e", "Ğ")
                subtitleCallback(
                    newSubtitleFile(
                        lang = subtitleLanguage,
                        url = subtitleUrl
                    )
                )
            }

            val qv = Regex("""["']file["']\s*:\s*av\(\s*["']([^"']+)["']\s*\)""", RegexOption.DOT_MATCHES_ALL)
                .find(videoReq)
                ?.groupValues?.get(1)
            val videoUrl = decodeP8(qv)

            callback(
                newExtractorLink(
                    source = this.name,
                    name = "Rapidvid",
                    url = videoUrl,
                    type = ExtractorLinkType.M3U8
                )
            )
        }
    }


    private fun decodeP8(encoded: String?): String {
        // 1. Ters çevir ve Base64 decode et
        val reversed = encoded?.reversed()

        val firstBytes = Base64.decode(
            reversed,
            Base64.DEFAULT
        )

        // JavaScript atob karşılığı: Latin-1 karakterleri
        val first = String(
            firstBytes,
            Charset.forName("ISO-8859-1")
        )

        // 2. K9L anahtarına göre karakterleri geri kaydır
        val key = "K9L"

        val shifted = buildString {
            first.forEachIndexed { index, char ->
                val shift = (key[index % 3].code % 5) + 1
                append((char.code - shift).toChar())
            }
        }

        // 3. İkinci Base64 decode
        val jsonBytes = Base64.decode(
            shifted,
            Base64.DEFAULT
        )

        val json = String(jsonBytes, Charsets.UTF_8)

        return json
    }
}