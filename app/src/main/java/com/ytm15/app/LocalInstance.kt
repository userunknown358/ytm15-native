package com.ytm15.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.CookieHandler
import java.net.CookieManager
import java.net.HttpURLConnection
import java.net.URL

/**
 * On-device "instance": the app talks to YouTube's InnerTube API directly, so no external
 * Invidious server is needed. It watches for YouTube blocking the device (HTTP 429/403,
 * "confirm you're not a bot", sign-in walls) and, when that happens, resets itself completely:
 * cookies, visitor identity, caches and client profile are all thrown away and rebuilt.
 */
object LocalInstance {
    enum class Health { UNKNOWN, HEALTHY, BLOCKED }

    class BlockedException(msg: String) : Exception(msg)

    @Volatile var health = Health.UNKNOWN
    @Volatile var message = "Not checked yet"
    @Volatile var lastCheck = 0L
    val resets: Int get() = Prefs.int("LOCAL_RESET_COUNT", 0)

    private const val BASE = "https://www.youtube.com/youtubei/v1/"
    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val VIDEOS_TAB = "EgZ2aWRlb3PyBgQKAjoA"
    private const val PLAYLISTS_TAB = "EglwbGF5bGlzdHPyBgQKAkIA"
    private const val PROBE_VIDEO = "jNQXAC9IAVQ"

    private class Client(val name: String, val id: Int, val version: String, val ua: String, val extra: Map<String, Any>)

    private val WEB = Client(
        "WEB", 1, "2.20250925.01.00",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36",
        mapOf("platform" to "DESKTOP")
    )
    private val ANDROID_VR = Client(
        "ANDROID_VR", 28, "1.60.19",
        "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L", "androidSdkVersion" to 32)
    )
    private val ANDROID = Client(
        "ANDROID", 3, "19.44.38", "com.google.android.youtube/19.44.38 (Linux; U; Android 14) gzip",
        mapOf("osName" to "Android", "osVersion" to "14", "androidSdkVersion" to 34)
    )
    private val playerClients = listOf(ANDROID_VR, ANDROID)

    private val cookieManager = CookieManager()
    @Volatile private var rotation = 0
    private val playerCache = HashMap<String, Pair<Long, PlayerResult>>()

    private var visitor: String
        get() = Prefs.str("LOCAL_VISITOR", "")
        set(v) { Prefs.setStr("LOCAL_VISITOR", v) }

    fun init() {
        try { CookieHandler.setDefault(cookieManager) } catch (_: Exception) {}
    }

    val enabled: Boolean get() = Prefs.useLocalInstance

    // ---- health / reset ----------------------------------------------------------
    /** Ask YouTube for a known public video. Blocked -> reset -> try again. */
    fun probe(): Health {
        try {
            guard { playerRaw(PROBE_VIDEO) }
            health = Health.HEALTHY
            message = "Working"
        } catch (e: ApiException) {
            if (health != Health.BLOCKED) { health = Health.UNKNOWN; message = e.message ?: "Check failed" }
        } catch (e: Exception) {
            health = Health.UNKNOWN
            message = "No connection to YouTube"
        }
        lastCheck = System.currentTimeMillis()
        return health
    }

    /** Throw everything away and start with a brand-new identity. */
    fun reset(reason: String) {
        synchronized(this) {
            try { cookieManager.cookieStore.removeAll() } catch (_: Exception) {}
            visitor = ""
            playerCache.clear()
            rotation++
            Prefs.setInt("LOCAL_RESET_COUNT", resets + 1)
            Prefs.setStr("LOCAL_LAST_RESET", java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.US).format(java.util.Date()))
            health = Health.UNKNOWN
            message = "Reset after block: $reason"
        }
        try { Thread.sleep(1500) } catch (_: InterruptedException) {}
        ensureVisitor()
    }

    private fun <T> guard(work: () -> T): T {
        try {
            val r = work()
            health = Health.HEALTHY
            return r
        } catch (e: BlockedException) {
            val why = e.message ?: "blocked"
            health = Health.BLOCKED
            reset(why)
            try {
                val r = work()
                health = Health.HEALTHY
                message = "Working (recovered after reset)"
                return r
            } catch (e2: BlockedException) {
                health = Health.BLOCKED
                message = "YouTube is still blocking this device after a reset"
                throw ApiException(message)
            }
        }
    }

    // ---- HTTP --------------------------------------------------------------------
    private fun ensureVisitor() {
        if (visitor.isNotEmpty()) return
        try {
            val r = rawPost("visitor_id", body(WEB), WEB)
            val v = r.optJSONObject("responseContext")?.optString("visitorData") ?: ""
            if (v.isNotEmpty()) visitor = v
        } catch (e: BlockedException) {
            throw e
        } catch (_: Exception) {}
    }

    private fun body(client: Client, vararg kv: Pair<String, Any>): JSONObject {
        val cl = JSONObject().put("clientName", client.name).put("clientVersion", client.version).put("hl", "en").put("gl", "US")
        for ((k, v) in client.extra) cl.put(k, v)
        val vis = visitor
        if (vis.isNotEmpty()) cl.put("visitorData", vis)
        val o = JSONObject().put("context", JSONObject().put("client", cl))
        for ((k, v) in kv) o.put(k, v)
        return o
    }

    private fun rawPost(endpoint: String, body: JSONObject, client: Client): JSONObject {
        val c = URL("$BASE$endpoint?prettyPrint=false&key=$KEY").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15000
            c.readTimeout = 25000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", client.ua)
            c.setRequestProperty("X-YouTube-Client-Name", client.id.toString())
            c.setRequestProperty("X-YouTube-Client-Version", client.version)
            c.setRequestProperty("Origin", "https://www.youtube.com")
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            val v = visitor
            if (v.isNotEmpty()) c.setRequestProperty("X-Goog-Visitor-Id", v)
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (code == 429 || code == 403) throw BlockedException("HTTP $code from YouTube")
            if (code !in 200..299) throw ApiException("YouTube error ($code)")
            return JSONObject(text)
        } finally {
            c.disconnect()
        }
    }

    private fun post(endpoint: String, b: JSONObject): JSONObject {
        ensureVisitor()
        return rawPost(endpoint, b, WEB)
    }

    // ---- player ------------------------------------------------------------------
    private class PlayerResult(val json: JSONObject, val client: Client)

    private fun playerRaw(id: String): PlayerResult {
        synchronized(playerCache) {
            val hit = playerCache[id]
            if (hit != null && System.currentTimeMillis() - hit.first < 60_000) return hit.second
        }
        ensureVisitor()
        val n = playerClients.size
        val start = rotation % n
        val order = playerClients.drop(start) + playerClients.take(start)
        var reason = ""
        for (cl in order) {
            val r = try {
                rawPost("player", body(cl, "videoId" to id, "contentCheckOk" to true, "racyCheckOk" to true), cl)
            } catch (e: ApiException) {
                reason = e.message ?: ""
                continue
            }
            val ps = r.optJSONObject("playabilityStatus")
            val status = ps?.optString("status") ?: ""
            val why = ps?.optString("reason") ?: ""
            if (status == "OK" && r.optJSONObject("streamingData") != null) {
                val res = PlayerResult(r, cl)
                synchronized(playerCache) { playerCache[id] = Pair(System.currentTimeMillis(), res) }
                return res
            }
            if (status == "LOGIN_REQUIRED" && !why.contains("age", true)) throw BlockedException(why.ifEmpty { "Sign-in required" })
            if (why.contains("bot", true)) throw BlockedException(why)
            reason = why.ifEmpty { status }
        }
        throw ApiException(reason.ifEmpty { "This video can't be played" })
    }

    fun streams(id: String): List<Stream> = guard {
        val pr = playerRaw(id)
        val sd = pr.json.getJSONObject("streamingData")
        val ua = pr.client.ua
        val byHeight = java.util.TreeMap<Int, Stream>()
        // best audio track for pairing with video-only streams
        var audioUrl = ""
        var audioRate = -1
        val adaptive = sd.optJSONArray("adaptiveFormats") ?: JSONArray()
        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            if (mime.startsWith("audio/mp4") && f.optString("url").isNotEmpty() && f.optInt("bitrate") > audioRate) {
                audioRate = f.optInt("bitrate"); audioUrl = f.optString("url")
            }
        }
        if (audioUrl.isNotEmpty()) {
            for (i in 0 until adaptive.length()) {
                val f = adaptive.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                val url = f.optString("url")
                if (!mime.startsWith("video/mp4") || !mime.contains("avc1") || url.isEmpty()) continue
                val h = f.optInt("height")
                if (h <= 0) continue
                val label = if (f.optInt("fps") > 30) "${h}p${f.optInt("fps")}" else "${h}p"
                val key = h * 100 + f.optInt("fps")
                byHeight[key] = Stream(url, label, mime, audioUrl, ua)
            }
        }
        val prog = sd.optJSONArray("formats") ?: JSONArray()
        for (i in 0 until prog.length()) {
            val f = prog.optJSONObject(i) ?: continue
            val url = f.optString("url")
            if (url.isEmpty()) continue
            val h = f.optInt("height")
            byHeight[h * 100 + f.optInt("fps")] = Stream(url, f.optString("qualityLabel").ifEmpty { "${h}p" }, f.optString("mimeType"), "", ua)
        }
        if (byHeight.isEmpty()) throw ApiException("No playable streams were returned for this video")
        byHeight.values.toList()
    }

    fun videoInfo(id: String): VideoInfo = guard {
        val pr = playerRaw(id)
        val vd = pr.json.optJSONObject("videoDetails") ?: throw ApiException("No video data")
        val nx = post("next", body(WEB, "videoId" to id))
        val related = parseItems(nx).filter { it.kind == Kind.VIDEO && it.id != id }
        val owner = ArrayList<JSONObject>()
        collect(nx, setOf("videoOwnerRenderer"), owner)
        val ow = owner.firstOrNull()
        VideoInfo(
            id, vd.optString("title"), vd.optString("author"), vd.optString("channelId"),
            fixUrl(at(ow, "thumbnail", "thumbnails", 0, "url") as? String),
            vd.optString("viewCount").toLongOrNull() ?: 0, -1,
            vd.optString("shortDescription"), "", txt(ow?.optJSONObject("subscriberCountText")), related, true
        )
    }

    // ---- browse / search -----------------------------------------------------------
    fun trending(type: String?): List<Item> = guard {
        var items: List<Item> = emptyList()
        if (type.isNullOrEmpty()) {
            try { items = parseItems(post("browse", body(WEB, "browseId" to "FEtrending"))).filter { it.kind == Kind.VIDEO } } catch (e: ApiException) {}
        }
        if (items.isEmpty()) {
            val q = if (type.isNullOrEmpty()) "trending" else "$type trending"
            items = parseItems(post("search", body(WEB, "query" to q))).filter { it.kind == Kind.VIDEO }
        }
        items
    }

    fun search(query: String, token: String?): Page<Item> = guard {
        val r = if (token.isNullOrEmpty()) post("search", body(WEB, "query" to query)) else post("search", body(WEB, "continuation" to token))
        Page(parseItems(r), lastToken(r))
    }

    fun channel(id: String): ChannelInfo = guard {
        val r = post("browse", body(WEB, "browseId" to id))
        val meta = r.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer")
            ?: throw ApiException("Channel not found")
        val banners = ArrayList<JSONObject>()
        collect(r, setOf("banner"), banners)
        val urls = ArrayList<String>()
        for (b in banners) urlsIn(b, urls)
        val subs = findString(r, "subscribers")?.replace(" subscribers", "") ?: ""
        ChannelInfo(
            id, meta.optString("title"),
            fixUrl(at(meta, "avatar", "thumbnails", 0, "url") as? String),
            if (urls.isEmpty()) "" else fixUrl(urls[urls.size / 2]),
            subs, meta.optString("description"), "", ""
        )
    }

    fun channelVideos(id: String, sort: String, cont: String): Page<Item> = guard {
        val r = if (cont.isEmpty()) post("browse", body(WEB, "browseId" to id, "params" to VIDEOS_TAB)) else post("browse", body(WEB, "continuation" to cont))
        var items = parseItems(r).filter { it.kind == Kind.VIDEO }
        if (sort == "popular") items = items.sortedByDescending { parseCount(it.views) }
        Page(items, lastToken(r))
    }

    fun channelPlaylists(id: String, cont: String): Page<Item> = guard {
        val r = if (cont.isEmpty()) post("browse", body(WEB, "browseId" to id, "params" to PLAYLISTS_TAB)) else post("browse", body(WEB, "continuation" to cont))
        Page(parseItems(r).filter { it.kind == Kind.PLAYLIST }, lastToken(r))
    }

    fun playlist(id: String, token: String): Pair<PlaylistInfo, String> = guard {
        val r = if (token.isEmpty()) post("browse", body(WEB, "browseId" to "VL$id")) else post("browse", body(WEB, "continuation" to token))
        val vids = parseItems(r).filter { it.kind == Kind.VIDEO }
        val title = at(r, "metadata", "playlistMetadataRenderer", "title") as? String ?: ""
        val count = findString(r, " videos")?.filter { it.isDigit() }?.toIntOrNull() ?: vids.size
        Pair(PlaylistInfo(id, title, vids.firstOrNull()?.author ?: "", vids.firstOrNull()?.authorId ?: "", count, vids), lastToken(r))
    }

    // ---- comments ------------------------------------------------------------------
    fun comments(videoId: String, cont: String): CommentPage = guard {
        var token = cont
        if (token.isEmpty()) {
            val nx = post("next", body(WEB, "videoId" to videoId))
            token = commentToken(nx)
            if (token.isEmpty()) throw ApiException("Comments are unavailable")
        }
        val r = post("next", body(WEB, "continuation" to token))
        val out = ArrayList<Comment>()

        // classic layout
        val threads = ArrayList<JSONObject>()
        collect(r, setOf("commentThreadRenderer"), threads)
        if (threads.isNotEmpty()) {
            for (t in threads) {
                val cr = ArrayList<JSONObject>()
                collect(t, setOf("commentRenderer"), cr)
                val c = cr.firstOrNull() ?: continue
                val replies = t.optJSONObject("replies")
                val rt = if (replies != null) firstToken(replies) else ""
                out.add(oldComment(c, rt))
            }
        } else {
            val singles = ArrayList<JSONObject>()
            collect(r, setOf("commentRenderer"), singles)
            for (c in singles) out.add(oldComment(c, ""))
        }
        // entity layout (2024+)
        if (out.isEmpty()) {
            val ents = ArrayList<JSONObject>()
            collect(r, setOf("commentEntityPayload"), ents)
            for (e in ents) {
                val p = e.optJSONObject("properties") ?: continue
                val a = e.optJSONObject("author")
                val tb = e.optJSONObject("toolbar")
                out.add(
                    Comment(
                        a?.optString("displayName") ?: "", a?.optString("channelId") ?: "",
                        fixUrl(a?.optString("avatarThumbnailUrl")), at(p, "content", "content") as? String ?: "",
                        p.optString("publishedTime"), parseCount(tb?.optString("likeCountNotliked") ?: ""),
                        a?.optBoolean("isCreator") ?: false, false, 0, ""
                    )
                )
            }
        }
        var total = 0L
        val headers = ArrayList<JSONObject>()
        collect(r, setOf("commentsHeaderRenderer"), headers)
        headers.firstOrNull()?.let { total = parseCount(txt(it.optJSONObject("countText"))) }
        CommentPage(total, out, lastToken(r, exclude = token))
    }

    private fun oldComment(c: JSONObject, replyToken: String): Comment = Comment(
        txt(c.optJSONObject("authorText")),
        at(c, "authorEndpoint", "browseEndpoint", "browseId") as? String ?: "",
        fixUrl(at(c, "authorThumbnail", "thumbnails", 0, "url") as? String),
        txt(c.optJSONObject("contentText")), txt(c.optJSONObject("publishedTimeText")),
        parseCount(txt(c.optJSONObject("voteCount"))),
        c.optBoolean("authorIsChannelOwner"), c.has("pinnedCommentBadge"),
        if (replyToken.isNotEmpty()) 1 else 0, replyToken
    )

    private fun commentToken(nx: JSONObject): String {
        val sections = ArrayList<JSONObject>()
        collect(nx, setOf("itemSectionRenderer"), sections)
        for (s in sections) if (s.optString("sectionIdentifier") == "comment-item-section") {
            val t = firstToken(s); if (t.isNotEmpty()) return t
        }
        val panels = ArrayList<JSONObject>()
        collect(nx, setOf("engagementPanelSectionListRenderer"), panels)
        for (p in panels) if (p.optString("panelIdentifier").contains("comments")) {
            val t = firstToken(p); if (t.isNotEmpty()) return t
        }
        return ""
    }

    // ---- parsing helpers -----------------------------------------------------------
    private fun fixUrl(u: String?): String = Api.fixUrl(u)

    private fun at(root: Any?, vararg keys: Any): Any? {
        var cur: Any? = root
        for (k in keys) {
            cur = when {
                cur is JSONObject && k is String -> cur.opt(k)
                cur is JSONArray && k is Int -> cur.opt(k)
                else -> return null
            }
        }
        return cur
    }

    private fun txt(o: Any?): String {
        if (o is String) return o
        if (o !is JSONObject) return ""
        val simple = o.optString("simpleText")
        if (simple.isNotEmpty()) return simple
        val runs = o.optJSONArray("runs")
        if (runs != null) {
            val sb = StringBuilder()
            for (i in 0 until runs.length()) sb.append(runs.optJSONObject(i)?.optString("text") ?: "")
            return sb.toString()
        }
        return o.optString("content")
    }

    /** Document-order walk that gathers every object stored under one of [keys]. */
    private fun collect(node: Any?, keys: Set<String>, out: MutableList<JSONObject>) {
        if (node is JSONObject) {
            val it = node.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = node.opt(k)
                if (k in keys && v is JSONObject) out.add(v) else collect(v, keys, out)
            }
        } else if (node is JSONArray) {
            for (i in 0 until node.length()) collect(node.opt(i), keys, out)
        }
    }

    private fun urlsIn(node: Any?, out: MutableList<String>) {
        if (node is JSONObject) {
            val it = node.keys()
            while (it.hasNext()) {
                val k = it.next(); val v = node.opt(k)
                if (k == "url" && v is String) out.add(v) else urlsIn(v, out)
            }
        } else if (node is JSONArray) for (i in 0 until node.length()) urlsIn(node.opt(i), out)
    }

    private fun findString(node: Any?, needle: String): String? {
        if (node is String) return if (node.contains(needle) && node.length < 60) node else null
        if (node is JSONObject) {
            val it = node.keys()
            while (it.hasNext()) { val r = findString(node.opt(it.next()), needle); if (r != null) return r }
        } else if (node is JSONArray) {
            for (i in 0 until node.length()) { val r = findString(node.opt(i), needle); if (r != null) return r }
        }
        return null
    }

    private fun firstToken(node: Any?): String {
        val l = ArrayList<JSONObject>()
        collect(node, setOf("continuationCommand"), l)
        return l.firstOrNull()?.optString("token") ?: ""
    }

    private fun lastToken(node: Any?, exclude: String = ""): String {
        val l = ArrayList<JSONObject>()
        collect(node, setOf("continuationCommand"), l)
        for (i in l.indices.reversed()) {
            val t = l[i].optString("token")
            if (t.isNotEmpty() && t != exclude) return t
        }
        return ""
    }

    fun parseCount(s: String): Long {
        val t = s.trim().uppercase().replace(",", "")
        val m = Regex("([0-9]*\\.?[0-9]+)\\s*([KMB]?)").find(t) ?: return 0
        val n = m.groupValues[1].toDoubleOrNull() ?: return 0
        val mult = when (m.groupValues[2]) { "K" -> 1_000.0; "M" -> 1_000_000.0; "B" -> 1_000_000_000.0; else -> 1.0 }
        return (n * mult).toLong()
    }

    private val itemKeys = setOf(
        "videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "playlistVideoRenderer",
        "lockupViewModel", "playlistRenderer", "gridPlaylistRenderer", "channelRenderer"
    )

    private fun parseItems(root: JSONObject): List<Item> {
        // collect() stops at the key name, so remember which key each object came from
        val out = ArrayList<Item>()
        walkItems(root, out)
        return out
    }

    private fun walkItems(node: Any?, out: MutableList<Item>) {
        if (node is JSONObject) {
            val it = node.keys()
            while (it.hasNext()) {
                val k = it.next(); val v = node.opt(k)
                if (k in itemKeys && v is JSONObject) {
                    val item = when (k) {
                        "lockupViewModel" -> lockup(v)
                        "playlistRenderer", "gridPlaylistRenderer" -> playlistItem(v)
                        "channelRenderer" -> channelItem(v)
                        else -> videoItem(v)
                    }
                    if (item != null) out.add(item)
                } else walkItems(v, out)
            }
        } else if (node is JSONArray) for (i in 0 until node.length()) walkItems(node.opt(i), out)
    }

    private fun videoItem(o: JSONObject): Item? {
        val id = o.optString("videoId"); if (id.isEmpty()) return null
        val by = o.optJSONObject("ownerText") ?: o.optJSONObject("shortBylineText") ?: o.optJSONObject("longBylineText")
        val authorId = at(by, "runs", 0, "navigationEndpoint", "browseEndpoint", "browseId") as? String ?: ""
        var length = txt(o.optJSONObject("lengthText"))
        if (length.isEmpty() && o.has("lengthSeconds")) length = Fmt.duration(o.optString("lengthSeconds").toLongOrNull() ?: 0)
        return Item(Kind.VIDEO, id, txt(o.optJSONObject("title")), txt(by), authorId, Api.videoThumb(id), length,
            txt(o.optJSONObject("viewCountText")), txt(o.optJSONObject("publishedTimeText")))
    }

    private fun lockup(o: JSONObject): Item? {
        val type = o.optString("contentType")
        val id = o.optString("contentId"); if (id.isEmpty()) return null
        val meta = at(o, "metadata", "lockupMetadataViewModel") as? JSONObject
        val title = txt(meta?.optJSONObject("title"))
        val parts = ArrayList<String>()
        val rows = at(meta, "metadata", "contentMetadataViewModel", "metadataRows") as? JSONArray
        if (rows != null) for (i in 0 until rows.length()) {
            val ps = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
            for (j in 0 until ps.length()) { val s = txt(at(ps.opt(j), "text")); if (s.isNotEmpty()) parts.add(s) }
        }
        var badge = ""
        val badges = ArrayList<JSONObject>()
        collect(o, setOf("thumbnailBadgeViewModel"), badges)
        if (badges.isNotEmpty()) badge = txt(badges[0].opt("text"))
        val views = parts.firstOrNull { it.contains("view", true) || it.contains("watching", true) } ?: ""
        val published = parts.firstOrNull { it.contains("ago", true) || it.contains("Streamed", true) || it.contains("Premiere", true) } ?: ""
        val author = parts.firstOrNull { it != views && it != published } ?: ""
        return when {
            type.contains("VIDEO") -> Item(Kind.VIDEO, id, title, author, "", Api.videoThumb(id), badge, views, published)
            type.contains("PLAYLIST") || type.contains("PODCAST") -> {
                val urls = ArrayList<String>(); urlsIn(o.optJSONObject("contentImage"), urls)
                Item(Kind.PLAYLIST, id, title, author, "", fixUrl(urls.firstOrNull()), badge.filter { it.isDigit() }, "", "")
            }
            else -> null
        }
    }

    private fun playlistItem(o: JSONObject): Item? {
        val id = o.optString("playlistId"); if (id.isEmpty()) return null
        val urls = ArrayList<String>(); urlsIn(o.opt("thumbnails") ?: o.opt("thumbnail"), urls)
        val count = o.optString("videoCount").ifEmpty { txt(o.optJSONObject("videoCountText")) }.filter { it.isDigit() }
        return Item(Kind.PLAYLIST, id, txt(o.optJSONObject("title")), txt(o.optJSONObject("shortBylineText")), "",
            fixUrl(urls.firstOrNull()), count)
    }

    private fun channelItem(o: JSONObject): Item? {
        val id = o.optString("channelId"); if (id.isEmpty()) return null
        val urls = ArrayList<String>(); urlsIn(o.opt("thumbnail"), urls)
        val subs = txt(o.optJSONObject("subscriberCountText")).let { if (it.contains("subscriber")) it else txt(o.optJSONObject("videoCountText")) }
        return Item(Kind.CHANNEL, id, txt(o.optJSONObject("title")), txt(o.optJSONObject("title")), id,
            fixUrl(urls.lastOrNull()), "", subs)
    }
}
