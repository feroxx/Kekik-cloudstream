// ! Bu araç @keyiflerolsun tarafından | @KekikAkademi için yazılmıştır.

package com.keyiflerolsun

import android.util.Log
import com.lagradost.cloudstream3.ErrorLoadingException
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.utils.*
import org.json.JSONObject

open class ContentX : ExtractorApi() {
    override val name            = "ContentX"
    override val mainUrl         = "https://contentx.me"
    override val requiresReferer = true

    override suspend fun getUrl(
    url: String,
    referer: String?,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
) {
    val extRef = referer ?: "https://dizilla.to"
    Log.d("Kekik_${this.name}", "url » $url")

    val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    val iResponse = app.get(
        url,
        referer = extRef,
        headers = mapOf("User-Agent" to ua, "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8")
    )
    val iSource = iResponse.text

    val npConfigMatch = Regex("""window\.NP_CONFIG\s*=\s*(\{.*?\});""", RegexOption.DOT_MATCHES_ALL).find(iSource)?.groupValues?.get(1)
    if (npConfigMatch != null) {
        val domain = Regex("""https?://[^/]+""").find(iResponse.url)?.value ?: mainUrl
        val config = JSONObject(npConfigMatch)
        val gateObj = config.optJSONObject("gate")
        val gateN = gateObj?.optString("n")
        val gateB = gateObj?.optInt("b", 12) ?: 12
        val token = if (!gateN.isNullOrEmpty()) calculateGateToken(iSource, gateN, gateB) else ""

        val subtitles = config.optJSONArray("subtitles")
        if (subtitles != null) {
            for (j in 0 until subtitles.length()) {
                val sub = subtitles.optJSONObject(j) ?: continue
                val subLang = sub.optString("label", "Altyazı")
                var subUrl = sub.optString("url")
                if (subUrl.isBlank()) continue
                if (token.isNotEmpty()) {
                    val sep = if (subUrl.contains("?")) "&" else "?"
                    subUrl += "${sep}p=$token"
                }
                subtitleCallback.invoke(
                    newSubtitleFile(lang = subLang, url = subUrl) {
                        this.headers = mapOf(
                            "Origin" to domain,
                            "Referer" to iResponse.url,
                            "User-Agent" to ua,
                            "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                        )
                    }
                )
            }
        }

        val innerSources = config.optJSONArray("sources")
        if (innerSources != null) {
            for (j in 0 until innerSources.length()) {
                val srcObj = innerSources.optJSONObject(j) ?: continue
                var apiUrl = srcObj.optString("master")
                if (apiUrl.isBlank()) continue
                if (token.isNotEmpty()) {
                    val sep = if (apiUrl.contains("?")) "&" else "?"
                    apiUrl += "${sep}p=$token"
                }
                callback.invoke(
                    newExtractorLink(
                        source = this.name,
                        name = this.name,
                        url = apiUrl,
                        type = ExtractorLinkType.M3U8
                    ) {
                        this.referer = iResponse.url
                        headers = mapOf(
                            "Origin" to domain,
                            "Referer" to iResponse.url,
                            "User-Agent" to ua,
                            "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                        )
                    }
                )
            }
            return
        }
    }

    val iExtract = Regex("""window\.openPlayer\('([^']+)'""").find(iSource)?.groups?.get(1)?.value ?: throw ErrorLoadingException("iExtract is null")

    val subUrls = mutableSetOf<String>()
    Regex(""""file":"((?:\\\\\"|[^"])+)","label":"((?:\\\\\"|[^"])+)"""").findAll(iSource).forEach {
        val (subUrlExt, subLangExt) = it.destructured

            val subUrl = subUrlExt.replace("\\/", "/").replace("\\u0026", "&").replace("\\", "")
            val subLang = subLangExt.replace("\\u0131", "ı").replace("\\u0130", "İ").replace("\\u00fc", "ü").replace("\\u00e7", "ç").replace("\\u011f", "ğ").replace("\\u015f", "ş")

        if (subUrl in subUrls) return@forEach
        subUrls.add(subUrl)

        subtitleCallback.invoke(
            SubtitleFile(
                lang = subLang,
                url = fixUrl(subUrl)
            )
        )
    }

    val vidSource = app.get("${mainUrl}/source2.php?v=${iExtract}", referer = extRef).text
    val vidExtract = Regex("""file":"([^"]+)""").find(vidSource)?.groups?.get(1)?.value ?: throw ErrorLoadingException("vidExtract is null")
    val m3uLink = vidExtract.replace("\\", "").let {
    if (it.contains("hotlinger") || it.contains("dplayer82.site")) {
        it.replace("m.php", "master.m3u8")
    } else {
        it
    }
}

    callback.invoke(
        newExtractorLink(
            source = this.name,
            name   = this.name,
            url    = m3uLink,
            type   = ExtractorLinkType.M3U8
        ) {
            headers = mapOf("Referer" to url,
			"User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Norton/124.0.0.0")
            quality = Qualities.Unknown.value
        }
    )

    val iDublaj = Regex(""","([^']+)","Türkçe""").find(iSource)?.groups?.get(1)?.value
    if (iDublaj != null) {
        val dublajSource = app.get("${mainUrl}/source2.php?v=${iDublaj}", referer = extRef).text
        val dublajExtract = Regex("""file":"([^"]+)""").find(dublajSource)!!.groups[1]?.value ?: throw ErrorLoadingException("dublajExtract is null")
        val dublajLink = dublajExtract.replace("\\", "").let {
            if (it.contains("hotlinger")) it.replace("m.php", "master.m3u8") else it
        }

        callback.invoke(
            newExtractorLink(
                source = this.name,
                name   = this.name,
                url    = dublajLink,
                type   = ExtractorLinkType.M3U8
            ) {
                headers = mapOf("Referer" to url,
				"User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Norton/124.0.0.0")
                quality = Qualities.Unknown.value
            }
        )
    }
 }

    private fun calculateGateToken(html: String, gateN: String, gateB: Int): String {
        return try {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val gateMatch = Regex(
                """window\.NP_GATE\s*=\s*function\s*\(([^)]+)\)\s*\{(.*?)\};""",
                RegexOption.DOT_MATCHES_ALL
            ).find(html)

            var radix = 10
            var wordIdx = 0
            var mask: Int? = null
            var shift = 32 - gateB
            var prefix = "$gateN:"
            var suffix = ""

            if (gateMatch != null) {
                val params = gateMatch.groupValues[1].split(",").map { it.trim() }
                val pN = params.getOrNull(0) ?: "_ri"
                val pHash = params.getOrNull(1) ?: "_mor"
                val body = gateMatch.groupValues[2]

                val saltMatch = Regex("""var\s+([A-Za-z0-9_$]+)\s*=\s*String\.fromCharCode\(([\d,\s]+)\)""").find(body)
                val saltVar = saltMatch?.groupValues?.get(1) ?: ""
                val saltVal = saltMatch?.groupValues?.get(2)?.split(",")
                    ?.mapNotNull { it.trim().toIntOrNull()?.toChar() }
                    ?.joinToString("") ?: ""

                val radixMatch = Regex("""var\s+([A-Za-z0-9_$]+)\s*=\s*[A-Za-z0-9_$]+\.toString\((\d+)\)""").find(body)
                val nonceVar = radixMatch?.groupValues?.get(1) ?: ""
                radix = radixMatch?.groupValues?.get(2)?.toIntOrNull() ?: 10

                val callMatch = Regex(Regex.escape(pHash) + """\(([^)]+)\)\[(\d+)\]""").find(body)
                val exprStr = callMatch?.groupValues?.get(1) ?: "$pN+$saltVar+$nonceVar+$saltVar"
                wordIdx = callMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0

                mask = Regex("""\]\s*&\s*(\d+)\s*\)\s*===\s*0""").find(body)?.groupValues?.get(1)?.toIntOrNull()
                val shiftMatch = Regex("""\]\s*>>>\s*(\d+)\s*\)\s*===\s*0""").find(body)?.groupValues?.get(1)?.toIntOrNull()
                if (shiftMatch != null) shift = shiftMatch

                val parts = exprStr.split("+").map { it.trim() }
                val preBuilder = StringBuilder()
                val sufBuilder = StringBuilder()
                var seenNonce = false
                for (p in parts) {
                    if (p == nonceVar && nonceVar.isNotEmpty()) {
                        seenNonce = true
                        continue
                    }
                    val resolved = when {
                        p == pN -> gateN
                        p == saltVar && saltVar.isNotEmpty() -> saltVal
                        (p.startsWith("'") && p.endsWith("'")) || (p.startsWith("\"") && p.endsWith("\"")) -> p.substring(1, p.length - 1)
                        else -> ""
                    }
                    if (!seenNonce) preBuilder.append(resolved) else sufBuilder.append(resolved)
                }
                if (seenNonce) {
                    prefix = preBuilder.toString()
                    suffix = sufBuilder.toString()
                }
            }

            val prefixBytes = prefix.toByteArray(Charsets.UTF_8)
            val suffixBytes = suffix.toByteArray(Charsets.UTF_8)
            val byteOffset = (wordIdx.coerceIn(0, 7)) * 4

            for (i in 0 until 10_000_000) {
                val nonce = i.toString(radix)
                md.reset()
                md.update(prefixBytes)
                md.update(nonce.toByteArray(Charsets.UTF_8))
                if (suffixBytes.isNotEmpty()) md.update(suffixBytes)
                val digest = md.digest()
                val word = ((digest[byteOffset].toInt() and 0xFF) shl 24) or
                        ((digest[byteOffset + 1].toInt() and 0xFF) shl 16) or
                        ((digest[byteOffset + 2].toInt() and 0xFF) shl 8) or
                        (digest[byteOffset + 3].toInt() and 0xFF)
                val matched = if (mask != null) (word and mask) == 0 else (word ushr shift) == 0
                if (matched) return nonce
            }
            ""
        } catch (_: Exception) {
            ""
        }
    }
}
