// ! Bu araç @keyiflerolsun tarafından | @KekikAkademi için yazılmıştır.

package com.keyiflerolsun

import android.util.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.nodes.Element
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import android.util.Base64

class DiziPalOriginal : MainAPI() {
    override var mainUrl              = "https://dizipal1.rest"
    override var name                 = "DiziPalOriginal"
    override val hasMainPage          = true
    override var lang                 = "tr"
    override val hasQuickSearch       = true
    override val supportedTypes       = setOf(TvType.TvSeries, TvType.Movie)

    // ! CloudFlare bypass
    override var sequentialMainPage = true        // * https://recloudstream.github.io/dokka/-cloudstream/com.lagradost.cloudstream3/-main-a-p-i/index.html#-2049735995%2FProperties%2F101969414
    // override var sequentialMainPageDelay       = 250L // ? 0.25 saniye
    // override var sequentialMainPageScrollDelay = 250L // ? 0.25 saniye

    override val mainPage = mainPageOf(
        "${mainUrl}/bolumler"                                      to "Son Bölümler",
        "${mainUrl}/diziler"                                       to "Yeni Diziler",
        "${mainUrl}/filmler"                                       to "Yeni Filmler",
        "${mainUrl}/platform/netflix"                              to "Netflix",
        "${mainUrl}/platform/exxen"                                to "Exxen",
        "${mainUrl}/platform/blutv"                                to "BluTV",
        "${mainUrl}/platform/disney-plus"                          to "Disney+",
        "${mainUrl}/platform/prime-video"                          to "Amazon Prime",
        "${mainUrl}/platform/tabii"                                to "Tabii",
        "${mainUrl}/platform/gain"                                 to "Gain",
        "${mainUrl}/platform/max"                                  to "Max",
        //"${mainUrl}/diziler?kelime=&durum=&tur=26&type=&siralama=" to "Anime",
        //"${mainUrl}/diziler?kelime=&durum=&tur=5&type=&siralama="  to "Bilimkurgu Dizileri",
        "${mainUrl}/kategori/bilim-kurgu"                                to "Bilimkurgu Filmleri",
        //"${mainUrl}/diziler?kelime=&durum=&tur=11&type=&siralama=" to "Komedi Dizileri",
        "${mainUrl}/kategori/komedi"                                    to "Komedi Filmleri",
        //"${mainUrl}/diziler?kelime=&durum=&tur=4&type=&siralama="  to "Belgesel Dizileri",
        "${mainUrl}/kategori/belgesel"                                  to "Belgesel Filmleri",
        //"${mainUrl}/diziler?kelime=&durum=&tur=25&type=&siralama=" to "Erotik Diziler",
        //"${mainUrl}/kategori/erotik"                                    to "Erotik Filmler",
        // "${mainUrl}/diziler?kelime=&durum=&tur=1&type=&siralama="  to "Aile",            // ! Fazla kategori olduğu için geç yükleniyor..
        // "${mainUrl}/diziler?kelime=&durum=&tur=2&type=&siralama="  to "Aksiyon",
        // "${mainUrl}/diziler?kelime=&durum=&tur=3&type=&siralama="  to "Animasyon",
        // "${mainUrl}/diziler?kelime=&durum=&tur=4&type=&siralama="  to "Belgesel",
        // "${mainUrl}/diziler?kelime=&durum=&tur=6&type=&siralama="  to "Biyografi",
        // "${mainUrl}/diziler?kelime=&durum=&tur=7&type=&siralama="  to "Dram",
        // "${mainUrl}/diziler?kelime=&durum=&tur=8&type=&siralama="  to "Fantastik",
        // "${mainUrl}/diziler?kelime=&durum=&tur=9&type=&siralama="  to "Gerilim",
        // "${mainUrl}/diziler?kelime=&durum=&tur=10&type=&siralama=" to "Gizem",
        // "${mainUrl}/diziler?kelime=&durum=&tur=12&type=&siralama=" to "Korku",
        // "${mainUrl}/diziler?kelime=&durum=&tur=13&type=&siralama=" to "Macera",
        // "${mainUrl}/diziler?kelime=&durum=&tur=14&type=&siralama=" to "Müzik",
        // "${mainUrl}/diziler?kelime=&durum=&tur=16&type=&siralama=" to "Romantik",
        // "${mainUrl}/diziler?kelime=&durum=&tur=17&type=&siralama=" to "Savaş",
        // "${mainUrl}/diziler?kelime=&durum=&tur=24&type=&siralama=" to "Yerli",
        // "${mainUrl}/diziler?kelime=&durum=&tur=18&type=&siralama=" to "Spor",
        // "${mainUrl}/diziler?kelime=&durum=&tur=19&type=&siralama=" to "Suç",
        // "${mainUrl}/diziler?kelime=&durum=&tur=20&type=&siralama=" to "Tarih",
        // "${mainUrl}/diziler?kelime=&durum=&tur=21&type=&siralama=" to "Western",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get(
            request.data,
        ).document
        val home     = if (request.data.contains("/bolumler")) {
            document.select("div.episodes-grid-home > a.episode-row-home, div.episodes-list-grid > a.episode-list-item").mapNotNull { it.sonBolumler() }
        } else {
            document.select("div.content-grid > article.grid-card, ul.content-grid > li").mapNotNull { it.diziler() }
        }

        return newHomePageResponse(request.name, home, hasNext=false)
    }

    private fun Element.sonBolumler(): SearchResponse? {
        val name      = this.selectFirst(".episode-row-title, .ep-title")?.text() ?: return null
        val episode   = this.selectFirst(".episode-row-detail, .ep-info")?.text()?.trim()?.replace(". Sezon ", "x")?.replace(". Bölüm", "") ?: return null
        val title     = "$name $episode"

        val href      = fixUrlNull(this.attr("href")) ?: return null
        val imgElement = this.selectFirst("img")
        val posterUrl = fixUrlNull(imgElement?.attr("data-src")?.ifEmpty { imgElement.attr("src") })

        val seriesUrl = href
            .replace(Regex("/\\d+-sezon/\\d+-bolum.*$"), "")
            .replace(Regex("-\\d+-sezon-\\d+-bolum.*$"), "") // Sonundaki sezon-bölüm tagini at
            .replace("/bolum/", "/dizi/")

        return newTvSeriesSearchResponse(title, seriesUrl, TvType.TvSeries) {
            this.posterUrl = posterUrl
        }
    }

    private fun Element.diziler(): SearchResponse? {
        val title     = this.selectFirst("h3.grid-card-title, div.card-info h3")?.text() ?: return null
        val href      = fixUrlNull(this.selectFirst("a")?.attr("href")) ?: return null
        val imgEl     = this.selectFirst("img")
        val posterUrl = fixUrlNull(imgEl?.attr("data-src")?.ifEmpty { imgEl.attr("src") })

        return if (href.contains("/film/")) {
            newMovieSearchResponse(title, href, TvType.Movie) { this.posterUrl = posterUrl }
        } else {
            newTvSeriesSearchResponse(title, href, TvType.TvSeries) { this.posterUrl = posterUrl }
        }
    }

    private fun DizipalSearchResult.toPostSearchResult(): SearchResponse? {
        // Zorunlu alanların kontrolü (Early return)
        val title = this.title ?: return null
        val href  = this.url ?: return null

        return if (this.type.equals("Dizi", ignoreCase = true)) {
            newTvSeriesSearchResponse(title, href, TvType.TvSeries) {
                this.posterUrl = this@toPostSearchResult.poster
                this.year      = this@toPostSearchResult.year
            }
        } else {
            newMovieSearchResponse(title, href, TvType.Movie) {
                this.posterUrl = this@toPostSearchResult.poster
                this.year      = this@toPostSearchResult.year
            }
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        // Arama URL'sini doğrudan parametre ile oluşturuyoruz
        val searchUrl = "$mainUrl/search?q=$query"

        val responseRaw = app.get(
            searchUrl,
            headers = mapOf(
                "Accept" to "application/json, text/javascript, */*; q=0.01",
                "X-Requested-With" to "XMLHttpRequest"
            ),
            referer = "$mainUrl/"
        )

        // JSON'ı yeni data class yapımızla parse ediyoruz
        val jsonResponse = AppUtils.tryParseJson<DizipalSearchData>(responseRaw.text) ?: return emptyList()

        val searchResponses = mutableListOf<SearchResponse>()

        // Eğer results null dönerse veya boşsa güvenli şekilde geçiyoruz
        jsonResponse.results?.forEach { item ->
            val title = item.title ?: return@forEach
            val url = item.url ?: return@forEach
            val poster = item.poster

            // Dizi mi Film mi olduğunu API'den gelen "type" alanına göre belirliyoruz
            if (item.type.equals("Dizi", ignoreCase = true) || url.contains("/dizi/")) {
                searchResponses.add(
                    newTvSeriesSearchResponse(title, url, TvType.TvSeries) {
                        this.posterUrl = poster
                        this.year = item.year
                    }
                )
            } else {
                searchResponses.add(
                    newMovieSearchResponse(title, url, TvType.Movie) {
                        this.posterUrl = poster
                        this.year = item.year
                    }
                )
            }
        }

        return searchResponses
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    override suspend fun load(url: String): LoadResponse? {
        // 1. BÖLÜM LİNKİ YÖNLENDİRMESİ
        if (url.contains("/bolum/") || Regex("""/\d+-sezon/\d+-bolum""").containsMatchIn(url)) {
            val seriesUrl = url.replace("/bolum/", "/dizi/")
                .replace(Regex("""/\d+-sezon/\d+-bolum.*"""), "")
                .replace(Regex("""-\d+-sezon.*"""), "")
            return load(seriesUrl)
        }

        val document = app.get(url).document

        // Genel Meta Bilgileri
        val poster = fixUrlNull(document.selectFirst("meta[property=og:image]")?.attr("content"))

        // .info-row veya .series-data-item içindeki yapısından veriyi çekiyoruz
        val year = document.selectFirst("div.info-row:contains(Yıl) span.info-value, div.series-data-item:contains(Yapım Yılı) time.value, div.series-data-item:contains(Yapım Yılı) span.value")?.text()?.trim()?.toIntOrNull()
        val description = document.selectFirst("p.series-summary, p.series-description, p.movie-summary")?.text()?.trim()

        // "Kategoriler" veya "Tür" altındaki etiketler
        val tags = document.select("div.info-row:contains(Kategoriler) span.info-value.categories a, div.series-data-item:contains(Tür) span.value").flatMap { el ->
            el.text().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

        val duration: Int? = null

        if (url.contains("/dizi/")) {
            val title = document.selectFirst("h1.series-title")?.text()?.removeSuffix(" izle")?.trim() ?: return null

            val episodes = mutableListOf<Episode>()
            val episodesDataJson = Regex("""window\.episodesData\s*=\s*(\{.*?\});\s*window\.""", RegexOption.DOT_MATCHES_ALL)
                .find(document.html())?.groupValues?.get(1)

            if (episodesDataJson != null) {
                try {
                    val seasonsObj = JSONObject(episodesDataJson)
                    val sKeys = seasonsObj.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: 0 }
                    for (sKey in sKeys) {
                        val sNum = sKey.toIntOrNull() ?: continue
                        val epsObj = seasonsObj.optJSONObject(sKey) ?: continue
                        val eKeys = epsObj.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: 0 }
                        for (eKey in eKeys) {
                            val eNum = eKey.toIntOrNull() ?: continue
                            val epObj = epsObj.optJSONObject(eKey) ?: continue
                            val epTitle = epObj.optString("title").takeIf { it.isNotBlank() } ?: "$eNum. Bölüm"
                            val epHref = "${url.trimEnd('/')}/$sNum-sezon/$eNum-bolum"
                            val epStill = epObj.optString("still_url").takeIf { it.isNotBlank() && it != "null" }
                            val epSummary = epObj.optString("summary").takeIf { it.isNotBlank() && it != "null" }
                            episodes.add(
                                newEpisode(epHref) {
                                    this.name = epTitle
                                    this.season = sNum
                                    this.episode = eNum
                                    this.posterUrl = epStill
                                    this.description = epSummary
                                }
                            )
                        }
                    }
                } catch (e: Exception) {
                    Log.e("DZP", "episodesData parse hatası: ${e.message}")
                }
            }

            if (episodes.isEmpty()) {
                document.select("div.episode-card a.episode-card-link, div.detail-episode-item-wrap a.detail-episode-item").forEach { anchor ->
                    val epHref = fixUrlNull(anchor.attr("href")) ?: return@forEach
                    val epName = anchor.attr("data-title").ifBlank {
                        anchor.selectFirst("div.episode-title, div.detail-episode-title")?.text()?.trim() ?: "Bölüm"
                    }
                    val subtitle = anchor.selectFirst("div.episode-season-info, div.detail-episode-subtitle")?.text()?.trim() ?: ""
                    val match = Regex("""(\d+)\.\s*[Ss]ezon\s*(\d+)\.\s*[Bb]ölüm""").find(subtitle)
                    val epSeason = anchor.attr("data-season").toIntOrNull() ?: match?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val epEpisode = anchor.attr("data-episode").toIntOrNull() ?: match?.groupValues?.getOrNull(2)?.toIntOrNull()

                    episodes.add(
                        newEpisode(epHref) {
                            this.name    = epName
                            this.episode = epEpisode
                            this.season  = epSeason
                        }
                    )
                }
            }

            return newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                this.posterUrl = poster
                this.year      = year
                this.plot      = description
                this.tags      = tags
                this.duration  = duration
            }
        } else {
            val title = document.selectFirst("h1.series-title, h1.movie-title")?.text()?.removeSuffix(" izle")?.trim()
                ?: document.selectFirst("meta[property=og:title]")?.attr("content")?.substringBefore(" izle")?.trim()
                ?: ""

            if (title.isEmpty()) return null

            return newMovieLoadResponse(title, url, TvType.Movie, url) {
                this.posterUrl = poster
                this.year      = year
                this.plot      = description
                this.tags      = tags
                this.duration  = duration
            }
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        Log.d("DZP", "Oynatılacak Bölüm Linki » $data")

        val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

        // ! Bölüm sayfaları, tarayıcı benzeri başlıklar olmadan "Doğrulama" (bot kontrolü) sayfası dönüyor
        val browserHeaders = mapOf(
            "User-Agent"                to userAgent,
            "Accept"                    to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language"           to "tr-TR,tr;q=0.9,en;q=0.8",
            "Sec-Fetch-Dest"            to "document",
            "Sec-Fetch-Mode"            to "navigate",
            "Sec-Fetch-Site"            to "none",
            "Sec-Fetch-User"            to "?1",
            "Upgrade-Insecure-Requests" to "1",
            "Cache-Control"             to "no-cache",
            "Pragma"                    to "no-cache"
        )

        // 1. AŞAMA: GET isteği atıp hem Token'ı hem de ÇEREZLERİ alıyoruz
        var getResponse = app.get(url = data, headers = browserHeaders)

        if (getResponse.text.contains("_bc\" content=") || getResponse.document.title().contains("Doğrulama", true)) {
            Log.w("DZP", "Bot kontrolü sayfası geldi, tekrar deneniyor..")
            getResponse = app.get(url = data, headers = browserHeaders)
        }

        val document = getResponse.document
        var foundAny = false

        val iframeHeaders = mapOf(
            "User-Agent"      to userAgent,
            "Accept"          to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8",
            "Sec-Fetch-Dest"  to "iframe",
            "Sec-Fetch-Mode"  to "navigate",
            "Sec-Fetch-Site"  to "cross-site"
        )

        // 1. YENİ OYNATICI (Montana Player: vod.mntplayer.com)
        val montanaFrame = document.selectFirst("iframe#montana-frame, div.montana-player iframe")
        val montanaSrc = montanaFrame?.attr("src")?.ifBlank { montanaFrame.attr("data-base") }?.trim()
        if (!montanaSrc.isNullOrEmpty()) {
            try {
                val mntResp = app.get(url = montanaSrc, referer = data, headers = iframeHeaders)
                val mntDoc = mntResp.document
                val dataSrc = mntDoc.selectFirst("div#player")?.attr("data-src")?.trim()
                    ?: Regex("""data-src=["']([^"']+\.m3u8[^"']*)["']""").find(mntResp.text)?.groupValues?.get(1)
                if (!dataSrc.isNullOrEmpty()) {
                    val mntOrigin = runCatching {
                        val u = java.net.URI(montanaSrc)
                        val port = if (u.port > 0) ":${u.port}" else ""
                        "${u.scheme}://${u.host}$port"
                    }.getOrNull() ?: "https://vod.mntplayer.com:8443"
                    val m3u8Url = if (dataSrc.startsWith("http")) dataSrc else "$mntOrigin/${dataSrc.trimStart('/')}"
                    callback.invoke(
                        newExtractorLink(
                            source = this.name,
                            name   = "Dizipal (Montana)",
                            url    = m3u8Url,
                            type   = ExtractorLinkType.M3U8
                        ) {
                            this.referer = montanaSrc
                            this.headers = mapOf(
                                "User-Agent" to userAgent,
                                "Referer"    to montanaSrc,
                                "Origin"     to mntOrigin
                            )
                            this.quality = Qualities.Unknown.value
                        }
                    )
                    foundAny = true
                }
            } catch (e: Exception) {
                Log.e("DZP", "Montana player çözümleme hatası: ${e.message}")
            }
        }

        // 2. YEDEK OYNATICI (window.episodesData veya iframe#player-iframe / iframe#series-iframe içindeki /embed/?token=...)
        val htmlText = getResponse.text
        val curSeason = Regex("""window\.currentWatchSeason\s*=\s*(\d+)""").find(htmlText)?.groupValues?.get(1)
            ?: Regex("""/(\d+)-sezon/\d+-bolum""").find(data)?.groupValues?.get(1)
        val curEpisode = Regex("""window\.currentWatchEpisode\s*=\s*(\d+)""").find(htmlText)?.groupValues?.get(1)
            ?: Regex("""/\d+-sezon/(\d+)-bolum""").find(data)?.groupValues?.get(1)
        val episodesDataJson = Regex("""window\.episodesData\s*=\s*(\{.*?\});\s*window\.""", RegexOption.DOT_MATCHES_ALL)
            .find(htmlText)?.groupValues?.get(1)

        var encPath: String? = null
        if (episodesDataJson != null && curSeason != null && curEpisode != null) {
            try {
                val epObj = JSONObject(episodesDataJson).optJSONObject(curSeason)?.optJSONObject(curEpisode)
                encPath = epObj?.optString("iframe_url_encrypted")?.takeIf { it.isNotBlank() }
                    ?: epObj?.optString("iframe_url")?.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                Log.e("DZP", "episodesData parse hatası: ${e.message}")
            }
        }

        // Film sayfaları (veya episodesData bulunamayan bölümler) için sayfadaki iframe'den /embed/?token=... al
        if (encPath.isNullOrEmpty()) {
            val playerFrame = document.selectFirst("iframe#player-iframe, iframe#series-iframe, iframe[data-src*='/embed/'], iframe[src*='/embed/']")
            val frameSrc = playerFrame?.attr("data-src")?.ifBlank { playerFrame.attr("src") }?.trim()
            if (!frameSrc.isNullOrEmpty() && !frameSrc.contains("fakeplayer.php", ignoreCase = true)) {
                encPath = frameSrc
            }
        }

        if (!encPath.isNullOrEmpty()) {
            if (resolveEmbedToken(encPath, data, iframeHeaders, userAgent, subtitleCallback, callback)) {
                foundAny = true
            }
        }

        val configToken = document.selectFirst("#videoContainer")?.attr("data-cfg")?.trim()

        if (configToken.isNullOrEmpty()) {
            if (foundAny) return true
            Log.e("DZP", "Sayfadan video config token'ı (data-cfg) alınamadı!")
            return false
        }

        val cookies = getResponse.headers.values("Set-Cookie")
            .mapNotNull { it.split(";").firstOrNull()?.trim()?.takeIf { p -> p.contains("=") } }
            .distinct()
            .joinToString("; ")
            .ifEmpty {
                getResponse.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }

        Log.d("DZP", "Bulunan Token » $configToken")
        Log.d("DZP", "Yakalanan Çerezler » $cookies")

        // 2. AŞAMA: data-cfg'yi çöz
        val configJson: JSONObject = if (configToken.trimStart().startsWith("{")) {
            // Nadir durum: direkt JSON gömülü
            try {
                JSONObject(configToken)
            } catch (e: Exception) {
                Log.e("DZP", "data-cfg JSON parse edilemedi: ${e.message}")
                return false
            }
        } else {
            // Normal durum: POST /ajax-player-config { cfg: token }
            val cfgResponse = app.post(
                url = "$mainUrl/ajax-player-config",
                data = mapOf("cfg" to configToken),
                referer = data,
                headers = mapOf(
                    "User-Agent"       to userAgent,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Accept"           to "application/json, text/javascript, */*; q=0.01",
                    "Cookie"           to cookies
                )
            )
            Log.d("DZP", "ajax-player-config yanıtı » ${cfgResponse.text}")
            try {
                JSONObject(cfgResponse.text)
            } catch (e: Exception) {
                Log.e("DZP", "ajax-player-config yanıtı JSON değil: ${e.message}")
                return false
            }
        }

        val innerConfig = configJson.optJSONObject("config") ?: configJson

        val embedUrlRaw: String? = when {
            innerConfig.has("v") -> {
                val vObj = innerConfig.optJSONObject("v")
                if (vObj != null) {
                    decryptEnc(vObj)
                } else {
                    val vStr = innerConfig.optString("v", "").trim()
                    when {
                        vStr.startsWith("{") -> {
                            try {
                                decryptEnc(JSONObject(vStr))
                            } catch (e: Exception) {
                                vStr
                            }
                        }
                        vStr.isNotBlank() -> vStr
                        else -> null
                    }
                }
            }
            else -> null
        }

        if (embedUrlRaw.isNullOrEmpty()) {
            Log.e("DZP", "Embed URL (v) bulunamadı veya decrypt edilemedi! config: $configJson")
            return false
        }

        val embedUrl = fixUrl(embedUrlRaw)
        val configType = innerConfig.optString("t", "embed").lowercase()
        Log.d("DZP", "Çözülen Embed URL » $embedUrl (tür: $configType)")

        // * config "t" alanı m3u8/mp4 ise "v" doğrudan oynatılabilir adrestir
        if (configType == "m3u8" || configType == "mp4") {
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name   = "Dizipal (Ana Sunucu)",
                    url    = embedUrl,
                    type   = if (configType == "m3u8") ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                ) {
                    referer = data
                    headers = mapOf(
                        "User-Agent"     to userAgent,
                        "Referer"        to data,
                        "Sec-Fetch-Site" to "cross-site"
                    )
                    quality = Qualities.Unknown.value
                }
            )
            return true
        }


        if (embedUrl.contains("imagestoo")) {
            
            val videoId = embedUrl.trimEnd('/').substringAfterLast("/")

            
            val imagestooApiUrl = "https://imagestoo.com/player/index.php?data=$videoId&do=getVideo"
            Log.d("DZP", "Imagestoo API URL » $imagestooApiUrl")

            
            val apiResponse = app.post(
                url = imagestooApiUrl,
                referer = embedUrl,
                headers = mapOf(
                    "User-Agent" to userAgent,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Accept" to "*/*"
                )
            )

            var sessionCookie = ""


            val playerToken = apiResponse.cookies["fireplayer_player"]

            if (!playerToken.isNullOrEmpty()) {
                sessionCookie = "fireplayer_player=$playerToken"
            } else {
                // 2. Eğer orada yoksa, Headers içinden manuel okuyalım.
                // Büyük/küçük harf duyarlılığından kaçınmak için ikisini de kontrol ediyoruz.
                val rawSetCookie = apiResponse.headers["Set-Cookie"] ?: apiResponse.headers["set-cookie"]

                // rawSetCookie bir String olarak döndü, artık String metodlarını güvenle kullanabiliriz
                if (rawSetCookie != null && rawSetCookie.contains("fireplayer_player")) {
                    // substringBefore yerine split kullanmak tip çıkarımı açısından her zaman daha garantilidir
                    val cleanCookie = rawSetCookie.split(";").firstOrNull()
                    if (cleanCookie != null) {
                        sessionCookie = "$cleanCookie;"
                    }
                }
            }

            Log.d("DZP", "Yakalanan Cookie » $sessionCookie")

            val responseText = apiResponse.text

            
            val videoSourceRaw = Regex(""""securedLink"\s*:\s*"([^"]+)"""").find(responseText)?.groupValues?.getOrNull(1)

            if (videoSourceRaw != null) {
                
                val cleanUrl = videoSourceRaw.replace("\\/", "/")
                val finalM3u8Url = fixUrl(cleanUrl)

                Log.d("DZP", "Imagestoo Çözülen Video Kaynağı » $finalM3u8Url")

                callback.invoke(
                    newExtractorLink(
                        source = this.name,
                        name = "Dizipal (Imagestoo)",
                        url = finalM3u8Url,
                        type = ExtractorLinkType.M3U8
                    ) {
                        referer = embedUrl
                        headers = mapOf(
                            "Cookie"         to sessionCookie,
                            "Referer"        to embedUrl,
                            "Sec-Fetch-Site" to "cross-site"
                        )
                        quality = Qualities.Unknown.value
                    }
                )


                return true

            } else {
                Log.e("DZP", "Imagestoo API yanıtından videoSource çıkarılamadı! Yanıt: $apiResponse")
                return false
            }
        }

        // 3. AŞAMA: Embed sayfasından gerçek video kaynağını (m3u8 / mp4) çek
        val embedHeaders = mapOf(
            "User-Agent"      to userAgent,
            "Accept"          to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "tr-TR,tr;q=0.9,en;q=0.8"
        )

        var embedSource = app.get(
            url     = embedUrl,
            referer = data,
            headers = embedHeaders
        ).text

        // * formationfeed.net gibi sağlayıcılar sadece kendi iframe'inden gelen isteklere izin veriyor
        if (embedSource.contains("Attention Required", true) || embedSource.contains("cf.errors", true)) {
            Log.w("DZP", "Embed sayfası Cloudflare'e takıldı, iframe başlıklarıyla tekrar deneniyor..")
            embedSource = app.get(
                url     = embedUrl,
                headers = embedHeaders + mapOf(
                    "Referer"        to data,
                    "Sec-Fetch-Dest" to "iframe",
                    "Sec-Fetch-Mode" to "navigate",
                    "Sec-Fetch-Site" to "cross-site"
                )
            ).text
        }

        val extractedUrl = Regex("""file\s*:\s*["']((?:https?:)?//[^"']+\.(?:m3u8|mp4)[^"']*)["']""")
            .find(embedSource)?.groupValues?.getOrNull(1)
            ?: Regex("""["']((?:https?:)?//[^"']+\.(?:m3u8|mp4)(?:\?[^"']*)?)["']""")
                .find(embedSource)?.groupValues?.getOrNull(1)

        if (extractedUrl == null) {
            Log.e("DZP", "Embed kaynağında geçerli bir video linki bulunamadı!")
            return false
        }

        val finalM3u8Url = when {
            extractedUrl.startsWith("//") -> "https:$extractedUrl"
            extractedUrl.startsWith("http") -> extractedUrl
            else -> "$embedUrl$extractedUrl"
        }
        Log.d("DZP", "Bulunan Video Kaynağı » $finalM3u8Url")

        // ! formationfeed CDN'i Referer + Sec-Fetch-Site olmadan 403 dönüyor
        val embedReferer = runCatching {
            val uri = java.net.URI(embedUrl)
            "${uri.scheme}://${uri.host}/"
        }.getOrNull() ?: "$mainUrl/"

        val streamHeaders = mapOf(
            "User-Agent"     to userAgent,
            "Referer"        to embedReferer,
            "Origin"         to embedReferer.trimEnd('/'),
            "Sec-Fetch-Site" to "cross-site"
        )

        val linkType = if (finalM3u8Url.contains(".m3u8", true)) {
            ExtractorLinkType.M3U8
        } else {
            ExtractorLinkType.VIDEO
        }

        callback.invoke(
            newExtractorLink(
                source = this.name,
                name   = "Dizipal (Ana Sunucu)",
                url    = finalM3u8Url,
                type   = linkType
            ) {
                referer = embedReferer
                headers = streamHeaders
                quality = Qualities.Unknown.value
            }
        )

        // 4. AŞAMA: Altyazıları (Tracks) Yakala
        val tracksBlockMatch = Regex("""tracks\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(embedSource)

        tracksBlockMatch?.groupValues?.getOrNull(1)?.let { tracksBlock ->
            val trackItemRegex = Regex("""\{(.*?)\}""", RegexOption.DOT_MATCHES_ALL)

            trackItemRegex.findAll(tracksBlock).forEach { itemMatch ->
                val itemStr = itemMatch.groupValues[1]

                val fileMatch = Regex("""file\s*:\s*["']([^"']+)["']""").find(itemStr)
                val labelMatch = Regex("""label\s*:\s*["']([^"']+)["']""").find(itemStr)

                val fileUrl = fileMatch?.groupValues?.getOrNull(1)
                val label = labelMatch?.groupValues?.getOrNull(1) ?: "Unknown"

                if (fileUrl != null && (fileUrl.endsWith(".vtt") || fileUrl.endsWith(".srt"))) {
                    subtitleCallback.invoke(
                        newSubtitleFile(
                            lang = label,
                            url  = if (fileUrl.startsWith("//")) "https:$fileUrl" else fileUrl
                        ) {
                            headers = streamHeaders
                        }
                    )
                }
            }
        }

        return true
    }

    /** `/embed/?token=...` ara sayfasını çözüp `videoSrc` ve `subtitlesData` çıkarır. */
    private suspend fun resolveEmbedToken(
        encPath: String,
        refererUrl: String,
        iframeHeaders: Map<String, String>,
        userAgent: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        return try {
            val tokenUrl = if (encPath.startsWith("http")) encPath else "${mainUrl.trimEnd('/')}/${encPath.trimStart('/')}"
            val tokenHtml = app.get(url = tokenUrl, referer = refererUrl, headers = iframeHeaders).text
            val chunksMatch = Regex("""var\s+_\s*=\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(tokenHtml)?.groupValues?.get(1)
            val playerUrl = if (chunksMatch != null) {
                Regex(""""([^"]+)"""").findAll(chunksMatch).mapNotNull { m ->
                    b64ToBytes(m.groupValues[1])?.toString(Charsets.UTF_8)
                }.joinToString("")
            } else {
                Regex("""<iframe[^>]+src=["']([^"']+)["']""").find(tokenHtml)?.groupValues?.get(1) ?: ""
            }

            if (!playerUrl.startsWith("http")) return false

            val playerResp = app.get(url = playerUrl, referer = "$mainUrl/", headers = iframeHeaders).text
            val pOrigin = runCatching {
                val u = java.net.URI(playerUrl)
                "${u.scheme}://${u.host}"
            }.getOrNull() ?: "https://dop.palv2.cfd"

            val playerStreamHeaders = mapOf(
                "User-Agent" to userAgent,
                "Referer"    to playerUrl,
                "Origin"     to pOrigin
            )

            // Altyazılar (var subtitlesData = [...])
            val subsMatch = Regex("""var\s+subtitlesData\s*=\s*(\[.*?\]);""", RegexOption.DOT_MATCHES_ALL).find(playerResp)?.groupValues?.get(1)
            if (!subsMatch.isNullOrBlank()) {
                runCatching {
                    val subsArr = org.json.JSONArray(subsMatch)
                    for (i in 0 until subsArr.length()) {
                        val subObj = subsArr.optJSONObject(i) ?: continue
                        val subUrl = subObj.optString("url").takeIf { it.isNotBlank() } ?: continue
                        val subLabel = subObj.optString("label", "Altyazı").ifBlank { "Altyazı" }
                        subtitleCallback.invoke(
                            newSubtitleFile(
                                lang = subLabel,
                                url  = fixUrl(subUrl)
                            ) {
                                this.headers = playerStreamHeaders
                            }
                        )
                    }
                }
            }

            val videoSrc = Regex("""var\s+videoSrc\s*=\s*["']([^"']+)["']""").find(playerResp)?.groupValues?.get(1)
            if (videoSrc.isNullOrEmpty()) return false

            val finalStreamUrl = if (videoSrc.startsWith("http")) videoSrc else "$pOrigin/${videoSrc.trimStart('/')}"
            val isDirect = playerResp.contains("var isDirectFile = true")
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name   = "Dizipal (Yedek)",
                    url    = finalStreamUrl,
                    type   = if (isDirect) ExtractorLinkType.VIDEO else ExtractorLinkType.M3U8
                ) {
                    this.referer = playerUrl
                    this.headers = playerStreamHeaders
                    this.quality = Qualities.Unknown.value
                }
            )
            true
        } catch (e: Exception) {
            Log.e("DZP", "embed token çözümleme hatası: ${e.message}")
            false
        }
    }
}

private fun b64ToBytes(s: String): ByteArray? = try {
    val normalized = s.replace('-', '+').replace('_', '/')
        .padEnd((s.length + 3) / 4 * 4, '=')
    Base64.decode(normalized, Base64.DEFAULT)
} catch (e: Exception) { null }

private fun xorBytes(a: ByteArray, b: ByteArray): ByteArray {
    val len = minOf(a.size, b.size)
    return ByteArray(len) { (a[it].toInt() xor b[it].toInt()).toByte() }
}

private fun decryptEnc(enc: JSONObject): String? {
    return try {
        val k1 = b64ToBytes(enc.getString("k1")) ?: return null
        val k2 = b64ToBytes(enc.getString("k2")) ?: return null
        val iv = b64ToBytes(enc.getString("iv")) ?: return null
        val ct = b64ToBytes(enc.getString("c"))  ?: return null

        val key = xorBytes(k1, k2)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            IvParameterSpec(iv)
        )
        String(cipher.doFinal(ct), Charsets.UTF_8).takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        Log.e("DZP", "decryptEnc hata: ${e.message}")
        null
    }
}
