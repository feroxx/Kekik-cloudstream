package com.keyiflerolsun

import android.util.Base64
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.network.CloudflareKiller
import com.lagradost.cloudstream3.utils.*
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.jsoup.Jsoup
import org.json.JSONObject
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private const val PRIVATE_AES_KEY = "9bYMCNQiWsXIYFWYAu7EkdsSbmGBTyUI"
private const val CHROME_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
private val jacksonMapper = ObjectMapper()

class SelcukFlix : MainAPI() {
    override var mainUrl              = "https://selcukflix.app"
    override var name                 = "SelcukFlix"
    override val hasMainPage          = true
    override var lang                 = "tr"
    override val hasQuickSearch       = false
    override val hasDownloadSupport   = true
    override val supportedTypes       = setOf(TvType.Movie, TvType.TvSeries)

    override var sequentialMainPage            = true
    override var sequentialMainPageDelay       = 50L
    override var sequentialMainPageScrollDelay = 50L

    private val cloudflareKiller by lazy { CloudflareKiller() }
    private val interceptor      by lazy { CloudflareInterceptor(cloudflareKiller) }

    class CloudflareInterceptor(private val cloudflareKiller: CloudflareKiller) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request  = chain.request()
            val response = chain.proceed(request)
            val doc      = Jsoup.parse(response.peekBody(10 * 1024).string())
            if (response.code == 503
                || doc.html().contains("Just a moment")
                || doc.html().contains("verifying")
                || doc.selectFirst("meta[name='cloudflare']") != null
            ) {
                return cloudflareKiller.intercept(chain)
            }
            return response
        }
    }

    override val mainPage = mainPageOf(
        "$mainUrl/film-izle"    to "Yeni Eklenen Filmler",
        //"$mainUrl/seri-filmler" to "Seri Filmler",
        "$mainUrl/dizi-izle"    to "Yeni Diziler",
    )

    private fun decryptAES(encryptedData: String): String? {
        if (encryptedData.isBlank()) return null
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            val bytes  = PRIVATE_AES_KEY.toByteArray(Charsets.UTF_8)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes, "AES"), IvParameterSpec(ByteArray(16)))
            String(cipher.doFinal(Base64.decode(encryptedData, 0)), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }

    private fun decodeSecureData(secureData: String): String? {
        return if (secureData.startsWith("eyJ")) {
            try { String(Base64.decode(secureData, 0), Charsets.UTF_8) } catch (_: Exception) { null }
        } else {
            decryptAES(secureData)
        }
    }

    private fun extractSecureData(html: String): String? {
        return try {
            val doc    = Jsoup.parse(html)
            val script = doc.selectFirst("script#__NEXT_DATA__")?.data() ?: return null
            val root   = jacksonMapper.readTree(script)
            root?.get("props")?.get("pageProps")?.get("secureData")?.asText()
        } catch (_: Exception) { null }
    }

    private fun extractNextFlightChunks(html: String): List<String> {
        val chunks = mutableListOf<String>()
        val doc = Jsoup.parse(html)
        doc.select("script").forEach { script ->
            val data = script.data()
            if (data.contains("self.__next_f.push([1,\"")) {
                val raw = data.substringAfter("self.__next_f.push([1,\"")
                    .substringBeforeLast("\"])")
                val decoded = raw
                    .replace("\\\"", "\"")
                    .replace("\\n", "\n")
                    .replace("\\/", "/")
                    .replace("\\\\", "\\")
                chunks.add(decoded)
            }
        }
        return chunks
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun decryptEncPayload(ciphertext: String, ivHex: String, saltHex: String, keyStr: String): String? {
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
            val spec = PBEKeySpec(keyStr.toCharArray(), hexToBytes(saltHex), 999, 256)
            val secretKey = SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, IvParameterSpec(hexToBytes(ivHex)))
            val ctBytes = Base64.decode(ciphertext.replace("\\/", "/"), Base64.DEFAULT)
            String(cipher.doFinal(ctBytes), Charsets.UTF_8).trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun fixPosterUrl(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        var url = raw
            .replace("images-macellan-online.cdn.ampproject.org/i/s/", "")
        url = Regex("file\\.[\\w.]+/").replace(url, "file.macellan.online/")
        url = Regex("images\\.[\\w.]+/").replace(url, "images.macellan.online/")
        url = url.replace("/f/f/", "/630/910/")
        return fixUrlNull(url)
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val data  = request.data
        val items = mutableListOf<SearchResponse>()

        val url = if (page > 1) "$data?page=$page" else data
        val doc = app.get(url, interceptor = interceptor).document

        val isSeries = data.contains("/dizi-izle") || data.contains("/dizi/")
        val isMovie  = data.contains("/film-izle") || data.contains("/film/")
        val isSeri   = data.contains("/seri-filmler")

        val cardSelector = when {
            isSeries -> "a[href*=/dizi/]"
            isMovie  -> "a[href*=/film/]"
            isSeri   -> "a[href*=/film/], a[href*=/seri-filmler/]"
            else     -> "a[href*=/film/], a[href*=/dizi/]"
        }

        doc.select(cardSelector).forEach { el ->
            val href  = fixUrlNull(el.attr("href")) ?: return@forEach
            if (href == "$mainUrl/film-izle"
                || href == "$mainUrl/dizi-izle"
                || href == "$mainUrl/seri-filmler") return@forEach

            val img   = el.selectFirst("img")
            val title = el.selectFirst("h2,h3")?.text()
                ?: img?.attr("alt")?.replace(Regex("\\d+\\.\\s*(Sezon|Bölüm)|izle", RegexOption.IGNORE_CASE), "")?.trim()
                ?: return@forEach
            if (title.isBlank()) return@forEach

            val poster = fixPosterUrl(
                img?.attr("data-src")?.takeIf { it.isNotBlank() } ?: img?.attr("src")
            )

            if (href.contains("/dizi/")) {
                items.add(newTvSeriesSearchResponse(title, href.substringBefore("/sezon"), TvType.TvSeries) { posterUrl = poster })
            } else {
                items.add(newMovieSearchResponse(title, href, TvType.Movie) { posterUrl = poster })
            }
        }

        return newHomePageResponse(request.name, items.distinctBy { it.url }, hasNext = items.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val results = mutableListOf<SearchResponse>()

        try {
            val searchUrl = "$mainUrl/api/mj"
            val payload = """{"action":"searchContentFullText","params":[${jacksonMapper.writeValueAsString(query)}]}"""
            val requestBody = payload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())

            val response = app.post(
                url = searchUrl,
                headers = mapOf(
                    "Accept" to "*/*",
                    "Accept-Language" to "tr,en-GB;q=0.9,en;q=0.8,en-US;q=0.7,tr-TR;q=0.6",
                    "Content-Type" to "application/json",
                    "Origin" to mainUrl,
                    "Referer" to "$mainUrl/arama-yap?s=${query.replace(" ", "+")}",
                    "Sec-Fetch-Dest" to "empty",
                    "Sec-Fetch-Mode" to "cors",
                    "Sec-Fetch-Site" to "same-origin",
                    "User-Agent" to "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36 Edg/158.0.0.0"
                ),
                requestBody = requestBody,
                referer = "$mainUrl/arama-yap?s=${query.replace(" ", "+")}",
                interceptor = interceptor
            ).text

            val rootNode: JsonNode? = try {
                jacksonMapper.readTree(response)
            } catch (_: Exception) {
                null
            }

            val encryptedData = rootNode?.get("response")?.asText()?.takeIf { it.isNotBlank() }
            val decoded: String? = if (encryptedData != null) {
                try {
                    decryptAES(encryptedData)?.trim()?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

// decoded varsa çözülmüş JSON'u, yoksa ham response/rootNode yapısını kullan
            val targetNode: JsonNode? = when {
                decoded != null -> try {
                    jacksonMapper.readTree(decoded)
                } catch (_: Exception) {
                    null
                }
                rootNode != null -> rootNode.get("response")?.takeIf { !it.isTextual } ?: rootNode
                else -> null
            }

            val itemsArray: JsonNode? = when {
                targetNode == null -> null
                targetNode.isArray -> targetNode
                targetNode.has("result") && targetNode.get("result").isArray -> targetNode.get("result")
                targetNode.has("results") && targetNode.get("results").isArray -> targetNode.get("results")
                targetNode.has("data") && targetNode.get("data").isArray -> targetNode.get("data")
                else -> null
            }

            itemsArray?.forEach { item: JsonNode ->
                val title = item.get("object_name")?.asText()?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
                val slug = item.get("used_slug")?.asText()?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
                val poster = item.get("object_poster_url")?.asText()?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { fixUrl(it) }
                val type = item.get("used_type")?.asText()?.trim() ?: ""
                val href = fixUrl(slug)

                if (!href.contains("/seri-filmler/")) {
                    if (type.equals("Movies", ignoreCase = true) || type.equals("Movie", ignoreCase = true)) {
                        results.add(newMovieSearchResponse(title, href, TvType.Movie) { posterUrl = poster })
                    } else {
                        results.add(newTvSeriesSearchResponse(title, href, TvType.TvSeries) { posterUrl = poster })
                    }
                }
            }
        } catch (_: Exception) {}

        if (results.isEmpty()) {
            try {
                val encodedQ = URLEncoder.encode(query, "UTF-8")
                val doc = app.get("$mainUrl/arama-yap?s=$encodedQ", interceptor = interceptor).document
                doc.select("a[href^=/film/], a[href^=/dizi/]").forEach { el ->
                    val href  = fixUrlNull(el.attr("href")) ?: return@forEach
                    if (href == "$mainUrl/film-izle" || href == "$mainUrl/dizi-izle") return@forEach
                    val img   = el.selectFirst("img")
                    val title = el.selectFirst("h2,h3")?.text()
                        ?: img?.attr("alt")?.replace(" izle", "")?.trim()
                        ?: return@forEach
                    val poster = fixPosterUrl(img?.attr("data-src")?.takeIf { it.isNotBlank() } ?: img?.attr("src"))
                    if (href.contains("/dizi/")) {
                        results.add(newTvSeriesSearchResponse(title, href.substringBefore("/sezon"), TvType.TvSeries) { posterUrl = poster })
                    } else {
                        results.add(newMovieSearchResponse(title, href, TvType.Movie) { posterUrl = poster })
                    }
                }
            } catch (_: Exception) {}
        }

        return results.distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse {
        val html     = app.get(url, interceptor = interceptor).text
        val isSeries = url.contains("/dizi/")

        var title       = Jsoup.parse(html).selectFirst("h1")?.text() ?: ""
        var poster      : String? = null
        var bgPoster    : String? = null
        var description : String? = null
        var year        : Int?    = null
        var tags        : List<String>? = null
        val episodes    = mutableListOf<Episode>()

        val secureDataRaw = extractSecureData(html)
        if (secureDataRaw != null) {
            val jsonText = decodeSecureData(secureDataRaw)
            if (jsonText != null) {
                try {
                    val json: JsonNode = jacksonMapper.readTree(jsonText)

                    val item: JsonNode? = json.get("contentItem")
                    if (item != null) {
                        val origTitle = item.get("original_title")?.asText()
                        if (!origTitle.isNullOrBlank() && origTitle != "null" && title.isBlank()) title = origTitle

                        val pUrl = item.get("poster_url")?.asText()
                        if (!pUrl.isNullOrBlank() && pUrl != "null") poster = pUrl

                        val bUrl = item.get("back_url")?.asText()
                        if (!bUrl.isNullOrBlank() && bUrl != "null") bgPoster = bUrl

                        val desc = item.get("description")?.asText()
                        if (!desc.isNullOrBlank() && desc != "null") {
                            description = desc.replace("\\n", "\n").replace("\\r", "").replace("\\", "")
                        }

                        val yearNode = item.get("release_year")
                        if (yearNode != null && !yearNode.isNull) year = yearNode.asInt().takeIf { it > 0 }

                        val cats = item.get("categories")?.asText()
                        if (!cats.isNullOrBlank() && cats != "null") {
                            tags = cats.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        }
                    }

                    if (isSeries) {
                        val seasons: JsonNode? = json.get("RelatedResults")
                            ?.get("getSerieSeasonAndEpisodes")
                            ?.get("result")
                        seasons?.forEach { season: JsonNode ->
                            val sNum = season.get("season_no")?.asInt() ?: return@forEach
                            season.get("episodes")?.forEach { ep: JsonNode ->
                                val eNum   = ep.get("episode_no")?.asInt() ?: return@forEach
                                val epText = ep.get("episode_text")?.asText()?.takeIf { it.isNotBlank() } ?: "Bölüm $eNum"
                                val epSlug = ep.get("used_slug")?.asText() ?: return@forEach
                                val epUrl  = fixUrl(epSlug)
                                episodes.add(newEpisode(epUrl) {
                                    this.name    = epText
                                    this.season  = sNum
                                    this.episode = eNum
                                })
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        poster   = fixPosterUrl(poster)
        bgPoster = fixPosterUrl(bgPoster)

        if (secureDataRaw == null) {
            val chunks = extractNextFlightChunks(html)
            val dataChunk = chunks.firstOrNull {
                it.contains("\"slots\":{") && (it.contains("\"mjTitle\"") || it.contains("\"seasons\":["))
            }
            if (dataChunk != null) {
                try {
                    val dataStart = dataChunk.indexOf("\"data\":{")
                    if (dataStart != -1) {
                        val jsonSub = dataChunk.substring(dataStart + 7)
                        val node = jacksonMapper.readTree(jsonSub)
                        if (title.isBlank()) {
                            title = node.get("title")?.asText()?.takeIf { it.isNotBlank() } ?: title
                        }
                        if (poster.isNullOrBlank()) {
                            poster = fixPosterUrl(
                                node.get("poster")?.asText()
                                    ?: node.get("posterUrl")?.asText()
                                    ?: node.get("img")?.asText()
                            )
                        }
                        if (bgPoster.isNullOrBlank()) {
                            bgPoster = fixPosterUrl(
                                node.get("backdrop")?.asText()
                                    ?: node.get("prerollImage")?.asText()
                            )
                        }
                        val slots = node.get("slots")
                        if (slots != null) {
                            if (description.isNullOrBlank()) {
                                val ov = slots.get("mjOverview")?.asText()
                                if (!ov.isNullOrBlank() && ov != "Bu dizi için özet henüz eklenmedi.") {
                                    description = ov
                                }
                            }
                            if (year == null) {
                                year = slots.get("mjYear")?.asText()?.trim()?.toIntOrNull()
                            }
                            if (tags.isNullOrEmpty()) {
                                val genreArr = slots.get("mjGenres")
                                if (genreArr != null && genreArr.isArray) {
                                    tags = genreArr.mapNotNull { it.get("label")?.asText()?.trim()?.takeIf { g -> g.isNotBlank() } }
                                } else {
                                    val gt = slots.get("mjGenreText")?.asText()
                                    if (!gt.isNullOrBlank()) {
                                        tags = gt.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                    }
                                }
                            }
                        }
                        if (isSeries && episodes.isEmpty()) {
                            node.get("seasons")?.forEach { season ->
                                val sNum = season.get("no")?.asInt() ?: return@forEach
                                season.get("episodes")?.forEach { ep ->
                                    val eNum = ep.get("n")?.asInt() ?: return@forEach
                                    val epTitle = ep.get("title")?.asText()?.takeIf { it.isNotBlank() } ?: "Bölüm $eNum"
                                    val epHref = ep.get("href")?.asText()?.takeIf { it.isNotBlank() } ?: return@forEach
                                    episodes.add(newEpisode(fixUrl(epHref)) {
                                        this.name = epTitle
                                        this.season = sNum
                                        this.episode = eNum
                                    })
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        if (isSeries && episodes.isEmpty()) {
            Jsoup.parse(html).select("a[href*=/sezon]").forEach { link ->
                val epUrl  = fixUrlNull(link.attr("href")) ?: return@forEach
                val epTxt  = link.text().takeIf { it.isNotEmpty() }
                    ?: link.selectFirst("h2,h3,span")?.text() ?: "Bölüm"
                val sMatch = Regex("/sezon-([0-9]+)").find(epUrl)
                val eMatch = Regex("/bolum-([0-9]+)").find(epUrl)
                val sNum   = sMatch?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
                val eNum   = eMatch?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
                episodes.add(newEpisode(epUrl) {
                    this.name    = epTxt
                    this.season  = sNum
                    this.episode = eNum
                })
            }
        }

        return if (isSeries) {
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes.distinctBy { it.data }) {
                posterUrl           = poster
                backgroundPosterUrl = bgPoster ?: poster
                plot                = description
                this.year           = year
                this.tags           = tags
            }
        } else {
            newMovieLoadResponse(title, url, TvType.Movie, url) {
                posterUrl           = poster
                backgroundPosterUrl = bgPoster ?: poster
                plot                = description
                this.year           = year
                this.tags           = tags
            }
        }
    }

    override suspend fun loadLinks(
        data             : String,
        isCasting        : Boolean,
        subtitleCallback : (SubtitleFile) -> Unit,
        callback         : (ExtractorLink) -> Unit
    ): Boolean {
        val html = app.get(
            data,
            interceptor = interceptor,
            headers = mapOf("User-Agent" to CHROME_UA, "Referer" to mainUrl)
        ).text

        // 1) Legacy __NEXT_DATA__ secureData path
        val secureDataRaw = extractSecureData(html)
        if (secureDataRaw != null) {
            val jsonText = decodeSecureData(secureDataRaw)
            if (jsonText != null) {
                val json: JsonNode? = try { jacksonMapper.readTree(jsonText) } catch (_: Exception) { null }
                val related: JsonNode? = json?.get("RelatedResults")
                if (related != null) {
                    val sourceContent: String? = if (data.contains("/dizi/") || data.contains("/bolum-")) {
                        related.get("getEpisodeSources")
                            ?.get("result")
                            ?.get(0)
                            ?.get("source_content")
                            ?.asText()
                    } else {
                        var content: String? = null
                        val firstPartId = related.get("getMoviePartsById")
                            ?.get("result")?.get(0)?.get("id")?.asInt()
                        if (firstPartId != null) {
                            content = related.get("getMoviePartSourcesById_$firstPartId")
                                ?.get("result")?.get(0)?.get("source_content")?.asText()
                        }
                        if (content.isNullOrBlank()) {
                            content = related.get("getMoviePartSourcesById")
                                ?.get("result")?.get(0)?.get("source_content")?.asText()
                        }
                        content
                    }

                    if (!sourceContent.isNullOrBlank()) {
                        val iframeUrl = Jsoup.parse(sourceContent).selectFirst("iframe")?.attr("src")
                        val fixed = fixUrlNull(iframeUrl)
                        if (fixed != null && resolveIframeUrl(fixed, data, "SelcukFlix", subtitleCallback, callback)) {
                            return true
                        }
                    }
                }
            }
        }

        // 2) Next.js App Router (__next_f) encrypted payload path
        var found = false
        val visitedPageUrls = mutableSetOf(data)
        if (extractEncryptedIframeFromHtml(html, data, subtitleCallback, callback)) {
            found = true
        }

        // Also check alternate language / source pages listed in "sources":[...]
        val chunks = extractNextFlightChunks(html)
        val srcChunk = chunks.firstOrNull { it.contains("\"sources\":[") }
        if (srcChunk != null) {
            try {
                val srcArrStr = "[" + srcChunk.substringAfter("\"sources\":[").substringBefore("]") + "]"
                val srcArr = jacksonMapper.readTree(srcArrStr)
                if (srcArr.isArray) {
                    for (item in srcArr) {
                        val href = item.get("href")?.asText()?.takeIf { it.isNotBlank() } ?: continue
                        val label = item.get("label")?.asText()?.takeIf { it.isNotBlank() } ?: this.name
                        val isActive = item.get("on")?.asBoolean() ?: false
                        val fullHref = fixUrl(href)
                        if (isActive || !visitedPageUrls.add(fullHref)) continue
                        try {
                            val altHtml = app.get(
                                fullHref,
                                interceptor = interceptor,
                                headers = mapOf("User-Agent" to CHROME_UA, "Referer" to data)
                            ).text
                            if (extractEncryptedIframeFromHtml(altHtml, fullHref, subtitleCallback, callback, label)) {
                                found = true
                            }
                        } catch (_: Exception) {}
                    }
                }
            } catch (_: Exception) {}
        }

        return found
    }

    private suspend fun extractEncryptedIframeFromHtml(
        html: String,
        refererUrl: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
        sourceLabel: String = this.name
    ): Boolean {
        val encRegex = Regex(
            """"enc"\s*:\s*\{\s*"ciphertext"\s*:\s*"([^"]+)"\s*,\s*"iv"\s*:\s*"([^"]+)"\s*,\s*"salt"\s*:\s*"([^"]+)"\s*\}\s*,\s*"k"\s*:\s*"([^"]+)""""
        )
        for (chunk in extractNextFlightChunks(html)) {
            val match = encRegex.find(chunk) ?: continue
            val (ciphertext, iv, salt, k) = match.destructured
            val decryptedUrl = decryptEncPayload(ciphertext, iv, salt, k) ?: continue
            val finalUrl = fixUrlNull(decryptedUrl) ?: continue
            if (resolveIframeUrl(finalUrl, refererUrl, sourceLabel, subtitleCallback, callback)) {
                return true
            }
        }
        return false
    }

    private suspend fun resolveIframeUrl(
        rawUrl: String,
        refererUrl: String,
        sourceLabel: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val finalUrl = rawUrl
            .replace("sn.dplayer74.site", "sn.hotlinger.com")
            .replace("sn.dplayer82.site", "sn.hotlinger.com")
            .replace("sn.dplayer.site",   "sn.hotlinger.com")

        try {
            val iframeResp = app.get(
                finalUrl,
                interceptor = interceptor,
                headers = mapOf(
                    "Referer" to refererUrl,
                    "User-Agent" to CHROME_UA,
                    "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                )
            )
            val iframeHtml = iframeResp.text
            val domain = Regex("""https?://[^/]+""").find(iframeResp.url)?.value ?: "https://four.pichive.online"

            val npConfigStr = Regex("""window\.NP_CONFIG\s*=\s*(\{.*?\});""", RegexOption.DOT_MATCHES_ALL)
                .find(iframeHtml)?.groupValues?.get(1)
            if (npConfigStr != null) {
                val config = JSONObject(npConfigStr)
                val gateObj = config.optJSONObject("gate")
                val gateN = gateObj?.optString("n")
                val gateB = gateObj?.optInt("b", 12) ?: 12
                val token = if (!gateN.isNullOrEmpty()) calculateGateToken(iframeHtml, gateN, gateB) else ""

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
                                    "Referer" to iframeResp.url,
                                    "User-Agent" to CHROME_UA,
                                    "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                                )
                            }
                        )
                    }
                }

                val innerSources = config.optJSONArray("sources")
                var added = false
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
                                name = sourceLabel,
                                url = apiUrl,
                                type = ExtractorLinkType.M3U8
                            ) {
                                this.referer = iframeResp.url
                                headers = mapOf(
                                    "Origin" to domain,
                                    "Referer" to iframeResp.url,
                                    "User-Agent" to CHROME_UA,
                                    "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                                )
                            }
                        )
                        added = true
                    }
                }
                if (added) return true
            }

            val openPlayerId = Regex("""window\.openPlayer\(\s*['"]([^'"]+)['"]""", RegexOption.DOT_MATCHES_ALL)
                .find(iframeHtml)?.groupValues?.get(1)
            if (openPlayerId != null) {
                val apiUrl = "$domain/source2.php?v=${URLEncoder.encode(openPlayerId, "UTF-8")}"
                val resp2 = app.get(
                    apiUrl,
                    interceptor = interceptor,
                    headers = mapOf(
                        "Referer" to iframeResp.url,
                        "User-Agent" to CHROME_UA,
                        "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                    )
                ).text
                val file = JSONObject(resp2)
                    .optJSONArray("playlist")?.optJSONObject(0)
                    ?.optJSONArray("sources")?.optJSONObject(0)
                    ?.optString("file").orEmpty()
                if (file.isNotBlank()) {
                    val streamUrl = file.replace("/m.php?v=", "/master.m3u8?v=")
                    callback.invoke(
                        newExtractorLink(
                            source = this.name,
                            name = sourceLabel,
                            url = streamUrl,
                            type = ExtractorLinkType.M3U8
                        ) {
                            this.referer = iframeResp.url
                            headers = mapOf(
                                "Origin" to domain,
                                "Referer" to iframeResp.url,
                                "User-Agent" to CHROME_UA,
                                "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
                            )
                        }
                    )
                    return true
                }
            }
        } catch (_: Exception) {}

        loadExtractor(finalUrl, refererUrl, subtitleCallback, callback)
        return true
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
