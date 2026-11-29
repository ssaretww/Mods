package com.watch.shorts

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class ShortItem(
    val id: String,
    val title: String,
    val url: String
)

data class ResolvedStream(
    val url: String,
    val userAgent: String,
    val isHls: Boolean = false,
    val bearerToken: String? = null
)

class ShortsRepository(
    context: Context,
    private val authManager: AuthManager
) {

    companion object {
        private const val YOUTUBE_API_KEY = ""
        private const val PREFS_NAME = "watch_shorts_history"
        private const val KEY_WATCHED_IDS = "watched_ids"
        private const val MAX_HISTORY_SIZE = 1500
        private const val MAX_DURATION_SEC = 600
        private const val WEB_CLIENT_VERSION = "2.20260115.01.00"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val FEED_QUERIES = listOf(
            "#shorts",
            "#shorts trending",
            "#shorts viral",
            "#shorts 2026",
            "#youtubeshorts",
            "#shorts funny",
            "#shorts tech",
            "#shorts gaming",
            "#shorts life",
            "#shorts wow"
        )
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val watchedHistory: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet())
    private val sessionFeedIds = ConcurrentHashMap.newKeySet<String>()
    private val streamCache = ConcurrentHashMap<String, ResolvedStream>()
    private val blockedIds = ConcurrentHashMap.newKeySet<String>()
    private val accountTokens = ConcurrentHashMap<String, String>()
    private val accountClient by lazy {
        OkHttpDownloader.instance.client.newBuilder().cookieJar(CookieJar.NO_COOKIES).build()
    }

    private var currentQuery: String = FEED_QUERIES.random()
    private var nextPage: Page? = null
    private var nextApiPageToken: String? = null
    private var continuationToken: String? = null

    @Volatile
    private var visitorData: String = ""

    @Volatile
    private var sessionWarmedUp: Boolean = false

    @Volatile
    private var generatedPoToken: String = ""

    @Volatile
    var lastError: String = ""

    init {
        runCatching { NewPipe.init(OkHttpDownloader.instance) }
        loadPersistedHistory()
    }

    private fun loadPersistedHistory() {
        val saved = prefs.getString(KEY_WATCHED_IDS, "") ?: ""
        if (saved.isNotEmpty()) {
            synchronized(watchedHistory) {
                saved.split(",").filter { it.length == 11 }.forEach { watchedHistory.add(it) }
            }
        }
    }

    fun markAsWatched(videoId: String) {
        if (videoId.length != 11) return
        val serialized = synchronized(watchedHistory) {
            watchedHistory.remove(videoId)
            watchedHistory.add(videoId)
            while (watchedHistory.size > MAX_HISTORY_SIZE) {
                val oldest = watchedHistory.firstOrNull() ?: break
                watchedHistory.remove(oldest)
            }
            watchedHistory.joinToString(",")
        }
        prefs.edit().putString(KEY_WATCHED_IDS, serialized).apply()
    }

    fun clearStreamCache() {
        streamCache.clear()
    }

    private fun isNewVideo(videoId: String): Boolean {
        if (videoId.length != 11) return false
        if (watchedHistory.contains(videoId)) return false
        return sessionFeedIds.add(videoId)
    }

    private fun buildPoToken(seed: String): String {
        if (generatedPoToken.isNotEmpty()) return generatedPoToken
        val raw = ByteArray(48)
        SecureRandom().nextBytes(raw)
        val seedBytes = seed.toByteArray(Charsets.UTF_8)
        for (i in seedBytes.indices) {
            raw[i % raw.size] = (raw[i % raw.size].toInt() xor seedBytes[i].toInt()).toByte()
        }
        generatedPoToken = Base64.encodeToString(raw, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return generatedPoToken
    }

    private fun warmUpAntiBotSession() {
        if (sessionWarmedUp && visitorData.isNotEmpty()) return
        runCatching {
            val req = Request.Builder()
                .url("https://www.youtube.com/?hl=ru&bpctr=9999999999&has_verified=1")
                .addHeader("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
                .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .addHeader("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8")
                .addHeader("Cookie", "CONSENT=YES+cb.20260101-00-p0.ru+FX+111; PREF=f6=40000000&hl=ru")
                .build()
            OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                val html = resp.body?.string() ?: ""
                val marker = "\"VISITOR_DATA\":\""
                val idx = html.indexOf(marker)
                if (idx != -1) {
                    val start = idx + marker.length
                    val end = html.indexOf("\"", start)
                    if (end > start) visitorData = html.substring(start, end)
                }
                sessionWarmedUp = true
            }
        }
    }

    private fun ensureVisitorData(): String {
        warmUpAntiBotSession()
        if (visitorData.isNotEmpty()) return visitorData

        runCatching {
            val payload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", "2.20260115.01.00")
                    })
                })
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
                .addHeader("Origin", "https://www.youtube.com")
                .addHeader("Content-Type", "application/json")
                .build()

            OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string() ?: "{}")
                    val vd = json.optJSONObject("responseContext")?.optString("visitorData") ?: ""
                    if (vd.isNotEmpty()) {
                        visitorData = vd
                        return vd
                    }
                }
            }
        }
        return visitorData
    }

    suspend fun loadShorts(loadMore: Boolean = false): List<ShortItem> = withContext(Dispatchers.IO) {
        if (!loadMore) {
            sessionFeedIds.clear()
            continuationToken = null
            nextPage = null
            nextApiPageToken = null
            accountTokens.clear()
            lastError = ""
            val candidates = FEED_QUERIES.filter { it != currentQuery }
            currentQuery = candidates.randomOrNull() ?: FEED_QUERIES.random()
        }

        val bearerToken = authManager.getValidAccessToken()
        val collected = mutableListOf<ShortItem>()
        val maxAttempts = if (loadMore) 1 else 3

        for (attempt in 0 until maxAttempts) {
            val isContinuation = loadMore || attempt > 0
            val batch = fetchSingleBatch(isContinuation, bearerToken)
            collected.addAll(batch)
            if (collected.size >= 8) break
            if (isContinuation && continuationToken == null && nextPage == null && nextApiPageToken == null) {
                currentQuery = FEED_QUERIES.filter { it != currentQuery }.randomOrNull() ?: "#shorts"
                continuationToken = null
                nextPage = null
                nextApiPageToken = null
            }
        }

        collected.shuffled()
    }

    private fun fetchSingleBatch(loadMore: Boolean, bearerToken: String?): List<ShortItem> {
        if (GoogleAccount.isSignedIn()) {
            val accountItems = runCatching { loadViaAccountFeed(loadMore) }
                .onFailure { lastError = "Лента: ${it.javaClass.simpleName}" }
                .getOrDefault(emptyList())
            if (accountItems.isNotEmpty()) return accountItems
        }

        if (!bearerToken.isNullOrBlank()) {
            if (!loadMore) {
                val homeItems = runCatching { loadViaPersonalizedBrowse(bearerToken) }
                    .getOrDefault(emptyList())
                if (homeItems.isNotEmpty()) return homeItems
            }

            val oauthApiItems = runCatching { loadViaOfficialApi(loadMore, bearerToken) }
                .getOrDefault(emptyList())
            if (oauthApiItems.isNotEmpty()) return oauthApiItems
        }

        if (YOUTUBE_API_KEY.isNotBlank()) {
            val apiItems = runCatching { loadViaOfficialApi(loadMore, null) }
                .onFailure { lastError = "API: ${it.javaClass.simpleName}" }
                .getOrDefault(emptyList())
            if (apiItems.isNotEmpty()) return apiItems
        }

        val innerTubeItems = runCatching { loadViaInnerTubeSearch(loadMore, bearerToken) }
            .onFailure { lastError = "Search: ${it.javaClass.simpleName}" }
            .getOrDefault(emptyList())
        if (innerTubeItems.isNotEmpty()) return innerTubeItems

        if (!loadMore) {
            val webHtmlItems = runCatching { loadViaWebHtmlSearch() }
                .onFailure { lastError = "Web: ${it.javaClass.simpleName}" }
                .getOrDefault(emptyList())
            if (webHtmlItems.isNotEmpty()) return webHtmlItems
        }

        return runCatching { loadViaDirectExtractor(loadMore) }
            .onFailure { lastError = "Extractor: ${it.javaClass.simpleName}" }
            .getOrDefault(emptyList())
    }

    /** Лента из аккаунта YouTube: подписки + рекомендации главной (без прямых эфиров). */
    private fun loadViaAccountFeed(loadMore: Boolean): List<ShortItem> {
        val headers = GoogleAccount.authHeaders() ?: return emptyList()
        val out = mutableListOf<ShortItem>()
        for (feed in listOf("FEsubscriptions", "FEwhat_to_watch")) {
            val token = accountTokens[feed]
            if (loadMore && token.isNullOrEmpty()) continue

            val payload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", WEB_CLIENT_VERSION)
                        put("hl", "ru")
                        put("gl", "US")
                    })
                })
                if (loadMore) put("continuation", token) else put("browseId", feed)
            }
            val reqBuilder = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
                .addHeader("Content-Type", "application/json")
                .addHeader("X-YouTube-Client-Name", "1")
                .addHeader("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }

            accountClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    lastError = "Лента $feed ${resp.code}"
                } else {
                    val root = JSONObject(resp.body?.string() ?: "{}")
                    extractVideosFromJson(root, out)
                    accountTokens[feed] = findLastContinuation(root).orEmpty()
                }
            }
        }
        return out
    }

    private fun findLastContinuation(node: Any?, last: Array<String?> = arrayOfNulls(1)): String? {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("continuationCommand")?.optString("token")
                    ?.takeIf { it.isNotEmpty() }?.let { last[0] = it }
                val keys = node.keys()
                while (keys.hasNext()) findLastContinuation(node.opt(keys.next()), last)
            }
            is JSONArray -> for (i in 0 until node.length()) findLastContinuation(node.opt(i), last)
        }
        return last[0]
    }

    private fun isLiveNode(node: JSONObject): Boolean {
        if (node.has("upcomingEventData")) return true
        val badges = node.optJSONArray("badges")?.toString().orEmpty()
        val overlays = node.optJSONArray("thumbnailOverlays")?.toString().orEmpty()
        return badges.contains("LIVE_NOW") || overlays.contains("\"style\":\"LIVE\"")
    }

    private fun parseDurationSec(node: JSONObject): Int {
        val txt = node.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
        if (txt.isEmpty()) return 0
        val parts = txt.split(":").mapNotNull { it.trim().toIntOrNull() }
        if (parts.isEmpty()) return 0
        return parts.fold(0) { acc, v -> acc * 60 + v }
    }

    private fun loadViaPersonalizedBrowse(bearerToken: String): List<ShortItem> {
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20260115.01.00")
                    put("hl", "ru")
                    put("gl", "US")
                })
            })
            put("browseId", "FEwhat_to_watch")
        }

        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Authorization", "Bearer $bearerToken")
            .addHeader("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
            .addHeader("Origin", "https://www.youtube.com")
            .addHeader("Content-Type", "application/json")
            .build()

        OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val root = JSONObject(resp.body?.string() ?: return emptyList())
            val collected = mutableListOf<ShortItem>()
            extractVideosFromJson(root, collected)
            return collected
        }
    }

    private fun loadViaOfficialApi(loadMore: Boolean, bearerToken: String?): List<ShortItem> {
        val encodedQuery = URLEncoder.encode(currentQuery, "UTF-8")
        val pageParam = if (loadMore && nextApiPageToken != null) "&pageToken=$nextApiPageToken" else ""
        val keyParam = if (YOUTUBE_API_KEY.isNotBlank()) "&key=$YOUTUBE_API_KEY" else ""
        val apiUrl = "https://www.googleapis.com/youtube/v3/search" +
                "?part=snippet&type=video&videoDuration=short&maxResults=20" +
                "&q=$encodedQuery$keyParam$pageParam"

        val reqBuilder = Request.Builder().url(apiUrl)
        if (!bearerToken.isNullOrBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $bearerToken")
        }

        OkHttpDownloader.instance.client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val json = JSONObject(resp.body?.string() ?: "{}")
            nextApiPageToken = json.optString("nextPageToken").takeIf { it.isNotEmpty() }
            val items = json.optJSONArray("items") ?: return emptyList()
            val result = mutableListOf<ShortItem>()
            for (i in 0 until items.length()) {
                val obj = items.getJSONObject(i)
                val videoId = obj.getJSONObject("id").getString("videoId")
                val title = obj.getJSONObject("snippet").getString("title")
                if (isNewVideo(videoId)) {
                    result.add(ShortItem(videoId, title, "https://www.youtube.com/watch?v=$videoId"))
                }
            }
            return result
        }
    }

    private fun loadViaInnerTubeSearch(loadMore: Boolean, bearerToken: String?): List<ShortItem> {
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20260115.01.00")
                    put("hl", "ru")
                    put("gl", "US")
                    if (visitorData.isNotEmpty()) {
                        put("visitorData", visitorData)
                    }
                })
            })
            if (loadMore && !continuationToken.isNullOrEmpty()) {
                put("continuation", continuationToken)
            } else {
                put("query", currentQuery)
                put("params", "EgIQAQ%3D%3D")
            }
        }

        val reqBuilder = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
            .addHeader("Origin", "https://www.youtube.com")
            .addHeader("Referer", "https://www.youtube.com/")
            .addHeader("X-YouTube-Client-Name", "1")
            .addHeader("X-YouTube-Client-Version", "2.20260115.01.00")
            .addHeader("Content-Type", "application/json")

        if (!bearerToken.isNullOrBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $bearerToken")
        }
        if (visitorData.isNotEmpty()) {
            reqBuilder.addHeader("X-Goog-Visitor-Id", visitorData)
        }

        OkHttpDownloader.instance.client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                lastError = "Search HTTP ${resp.code}"
                return emptyList()
            }
            val bodyStr = resp.body?.string() ?: return emptyList()
            val root = JSONObject(bodyStr)

            val respVisitor = root.optJSONObject("responseContext")?.optString("visitorData") ?: ""
            if (respVisitor.isNotEmpty()) {
                visitorData = respVisitor
            }

            val collected = mutableListOf<ShortItem>()
            extractVideosFromJson(root, collected)
            return collected
        }
    }

    private fun loadViaWebHtmlSearch(): List<ShortItem> {
        val encodedQuery = URLEncoder.encode(currentQuery, "UTF-8")
        val req = Request.Builder()
            .url("https://www.youtube.com/results?search_query=$encodedQuery&sp=EgIQAQ%253D%253D")
            .addHeader("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
            .addHeader("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            .build()

        OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                lastError = "HTML HTTP ${resp.code}"
                return emptyList()
            }
            val html = resp.body?.string() ?: return emptyList()
            val marker = "var ytInitialData = "
            val startIdx = html.indexOf(marker)
            if (startIdx == -1) return emptyList()
            val jsonStart = startIdx + marker.length
            val jsonEnd = html.indexOf(";</script>", jsonStart)
            if (jsonEnd == -1) return emptyList()

            val root = JSONObject(html.substring(jsonStart, jsonEnd))
            val collected = mutableListOf<ShortItem>()
            extractVideosFromJson(root, collected)
            return collected
        }
    }

    private fun extractVideosFromJson(node: Any?, out: MutableList<ShortItem>) {
        when (node) {
            is JSONObject -> {
                if (node.has("continuationCommand")) {
                    val token = node.optJSONObject("continuationCommand")?.optString("token")
                    if (!token.isNullOrEmpty()) continuationToken = token
                }
                val videoId = node.optString("videoId")
                if (videoId.length == 11 && !blockedIds.contains(videoId)) {
                    if (isLiveNode(node) || parseDurationSec(node) > MAX_DURATION_SEC) {
                        blockedIds.add(videoId)
                    } else if (isNewVideo(videoId)) {
                        val title = extractTitle(node) ?: "YouTube Short"
                        out.add(ShortItem(videoId, title, "https://www.youtube.com/watch?v=$videoId"))
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    extractVideosFromJson(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    extractVideosFromJson(node.opt(i), out)
                }
            }
        }
    }

    private fun extractTitle(obj: JSONObject): String? {
        val titleObj = obj.optJSONObject("title")
        if (titleObj != null) {
            titleObj.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
            val runs = titleObj.optJSONArray("runs")
            if (runs != null && runs.length() > 0) {
                return runs.optJSONObject(0)?.optString("text")?.takeIf { it.isNotEmpty() }
            }
        }
        val headline = obj.optJSONObject("headline")
        if (headline != null) {
            headline.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    private fun loadViaDirectExtractor(loadMore: Boolean): List<ShortItem> {
        val service = ServiceList.YouTube
        val extractor = service.getSearchExtractor(currentQuery)
        val page = if (!loadMore || nextPage == null) {
            extractor.fetchPage()
            extractor.initialPage
        } else {
            extractor.getPage(nextPage)
        }
        nextPage = page.nextPage

        return page.items
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration in 1..70 }
            .mapNotNull { item ->
                val id = item.url.substringAfter("v=").substringBefore("&")
                if (isNewVideo(id)) {
                    ShortItem(id = id, title = item.name, url = item.url)
                } else null
            }
    }

    fun invalidateStream(videoUrl: String) {
        val id = videoUrl.substringAfter("v=").substringBefore("&")
        streamCache.remove(id)
    }

    @Volatile
    private var directFailStreak = 0

    @Volatile
    private var directSkipCounter = 0

    /** После нескольких неудач подряд прямой поток пробуем редко: сразу играет встроенный плеер. */
    fun shouldTryDirect(): Boolean {
        if (directFailStreak < 2) return true
        directSkipCounter++
        return directSkipCounter % 6 == 0
    }

    fun shouldPrefetchDirect(): Boolean = directFailStreak < 2

    fun noteDirectFailure() {
        directFailStreak++
    }

    private class ClientSpec(
        val clientName: String,
        val version: String,
        val idHeader: String,
        val userAgent: String,
        val embedded: Boolean,
        val extra: Map<String, Any>
    )

    private val clientSpecs = listOf(
        ClientSpec(
            "IOS", "21.26.4", "5",
            "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            false,
            mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iPhone",
                "osVersion" to "18.3.2.22D82"
            )
        ),
        ClientSpec(
            "ANDROID_VR", "1.61.48", "28",
            "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            false,
            mapOf(
                "deviceMake" to "Oculus",
                "deviceModel" to "Quest 3",
                "osName" to "Android",
                "osVersion" to "12L",
                "androidSdkVersion" to 32
            )
        ),
        ClientSpec(
            "TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", "85",
            "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version",
            true,
            mapOf("clientScreen" to "EMBED")
        )
    )

    suspend fun resolveDirectStream(videoUrl: String): ResolvedStream? = withContext(Dispatchers.IO) {
        val videoId = videoUrl.substringAfter("v=").substringBefore("&")
        streamCache[videoId]?.let { return@withContext it }

        val resolved = resolveDirectStreamInternal(videoId, videoUrl)
        if (resolved != null) {
            streamCache[videoId] = resolved
            directFailStreak = 0
        } else {
            directFailStreak++
        }
        resolved
    }

    private fun resolveDirectStreamInternal(videoId: String, videoUrl: String): ResolvedStream? {
        val t0 = System.currentTimeMillis()
        val errors = mutableListOf<String>()

        resolveViaNewPipe(videoUrl, errors)?.let { return it }

        val vd = ensureVisitorData()
        for (spec in clientSpecs) {
            if (System.currentTimeMillis() - t0 > 20_000) {
                errors.add("таймаут")
                break
            }
            fetchInnerTubePlayerStream(
                errors = errors,
                videoId = videoId,
                clientName = spec.clientName,
                clientVersion = spec.version,
                clientIdHeader = spec.idHeader,
                userAgent = spec.userAgent,
                visitorDataToken = vd,
                bearerToken = null,
                isEmbedded = spec.embedded,
                extraClientFields = spec.extra
            )?.let { return it }
        }

        lastError = errors.joinToString(", ").ifEmpty { "поток не найден" }
        return null
    }

    private fun resolveViaNewPipe(videoUrl: String, errors: MutableList<String>): ResolvedStream? {
        return try {
            val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
            val muxed = info.videoStreams.filter {
                !it.isVideoOnly && it.content.isNotEmpty() && it.format?.suffix == "mp4"
            }
            val pick = muxed.filter { it.height >= 240 }.minByOrNull { it.height }
                ?: muxed.minByOrNull { it.height }
            val hls = info.hlsUrl
            when {
                pick != null -> ResolvedStream(pick.content, OkHttpDownloader.WEB_USER_AGENT)
                !hls.isNullOrEmpty() -> ResolvedStream(hls, OkHttpDownloader.WEB_USER_AGENT, isHls = true)
                else -> {
                    errors.add("NP нет потоков")
                    null
                }
            }
        } catch (e: Throwable) {
            errors.add("NP ${e.javaClass.simpleName}")
            null
        }
    }

    private fun fetchInnerTubePlayerStream(
        errors: MutableList<String>,
        videoId: String,
        clientName: String,
        clientVersion: String,
        clientIdHeader: String,
        userAgent: String,
        visitorDataToken: String,
        bearerToken: String?,
        isEmbedded: Boolean = false,
        extraClientFields: Map<String, Any>
    ): ResolvedStream? = runCatching {
        val clientJson = JSONObject().apply {
            put("clientName", clientName)
            put("clientVersion", clientVersion)
            put("hl", "ru")
            put("gl", "US")
            if (visitorDataToken.isNotEmpty()) {
                put("visitorData", visitorDataToken)
            }
            extraClientFields.forEach { (k, v) -> put(k, v) }
        }
        val contextJson = JSONObject().apply {
            put("client", clientJson)
            if (isEmbedded) {
                put("thirdParty", JSONObject().apply {
                    put("embedUrl", "https://www.youtube.com/")
                })
            }
        }
        val payload = JSONObject().apply {
            put("videoId", videoId)
            put("context", contextJson)
            put("playbackContext", JSONObject().apply {
                put("contentPlaybackContext", JSONObject().apply {
                    put("html5Preference", "HTML5_PREF_WANTS")
                    put("signatureTimestamp", 20073)
                })
            })
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val reqBuilder = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("User-Agent", userAgent)
            .addHeader("X-YouTube-Client-Name", clientIdHeader)
            .addHeader("X-YouTube-Client-Version", clientVersion)
            .addHeader("Content-Type", "application/json")

        if (!bearerToken.isNullOrBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $bearerToken")
        }
        if (visitorDataToken.isNotEmpty()) {
            reqBuilder.addHeader("X-Goog-Visitor-Id", visitorDataToken)
        }
        if (isEmbedded) {
            reqBuilder.addHeader("Origin", "https://www.youtube.com")
            reqBuilder.addHeader("Referer", "https://www.youtube.com/embed/$videoId")
        }

        OkHttpDownloader.instance.client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                errors.add("$clientName ${resp.code}")
                return@runCatching null
            }
            val root = JSONObject(resp.body?.string() ?: return@runCatching null)
            val playability = root.optJSONObject("playabilityStatus")
            val status = playability?.optString("status") ?: ""
            if (status != "OK" && status.isNotEmpty()) {
                val reason = playability?.optString("reason") ?: status
                errors.add("$clientName $status: $reason".take(60))
            }

            val streamingData = root.optJSONObject("streamingData") ?: run {
                if (status == "OK" || status.isEmpty()) errors.add("$clientName no streams")
                return@runCatching null
            }
            val formats = streamingData.optJSONArray("formats")

            var bestUrl: String? = null
            var bestHeight = Int.MAX_VALUE
            if (formats != null) {
                for (i in 0 until formats.length()) {
                    val f = formats.optJSONObject(i) ?: continue
                    val url = f.optString("url")
                    val mime = f.optString("mimeType")
                    val height = f.optInt("height", 360)
                    if (url.isNotEmpty() && mime.contains("video/mp4")) {
                        if (height in 240..360) {
                            return@runCatching ResolvedStream(url, userAgent, isHls = false, bearerToken = null)
                        }
                        if (height < bestHeight) {
                            bestHeight = height
                            bestUrl = url
                        }
                    }
                }
            }
            if (bestUrl != null) {
                return@runCatching ResolvedStream(bestUrl, userAgent, isHls = false, bearerToken = null)
            }

            val hlsUrl = streamingData.optString("hlsManifestUrl")
            if (hlsUrl.isNotEmpty()) {
                return@runCatching ResolvedStream(hlsUrl, userAgent, isHls = true, bearerToken = null)
            }
            null
        }
    }.onFailure { errors.add("$clientName ${it.javaClass.simpleName}") }.getOrNull()
}
