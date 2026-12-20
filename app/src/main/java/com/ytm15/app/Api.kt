package com.ytm15.app

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class ApiException(message: String) : Exception(message)

/** Tiny background-work helper (replaces XMLHttpRequest callbacks). */
object Bg {
    private val pool = Executors.newFixedThreadPool(6)
    val main = Handler(Looper.getMainLooper())

    fun <T> run(work: () -> T, ok: (T) -> Unit, fail: (Exception) -> Unit = {}) {
        pool.execute {
            try {
                val r = work()
                main.post { ok(r) }
            } catch (e: Exception) {
                main.post { fail(e) }
            }
        }
    }

    fun io(work: () -> Unit) { pool.execute { try { work() } catch (_: Exception) {} } }
}

object Api {
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun http(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", Config.USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        for ((k, v) in headers) c.setRequestProperty(k, v)
        try {
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
            val body = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
            if (code !in 200..299) {
                var msg = "Server error ($code)"
                try {
                    val o = JSONObject(body)
                    val e = o.optString("error", o.optString("message", ""))
                    if (e.isNotEmpty()) msg = e
                } catch (_: Exception) {}
                throw ApiException(msg)
            }
            return body
        } finally {
            c.disconnect()
        }
    }

    private fun rapid(path: String): JSONObject {
        val body = http(
            Config.YT_API_BASE + path,
            mapOf("x-rapidapi-key" to Prefs.rapidApiKey, "x-rapidapi-host" to Config.YT_API_HOST)
        )
        val o = JSONObject(body)
        if (o.has("error") && !o.isNull("error") && o.optString("error").isNotEmpty() && !o.has("data") && !o.has("title"))
            throw ApiException(o.optString("error"))
        return o
    }

    private fun inv(path: String): String = http(Prefs.invidiousUrl + path)

    // ---- helpers ----------------------------------------------------------
    fun fixUrl(u: String?): String {
        if (u.isNullOrEmpty()) return ""
        return when {
            u.startsWith("//") -> "https:$u"
            u.startsWith("/") -> Prefs.invidiousUrl.trimEnd('/') + u
            else -> u
        }
    }
    private fun thumbFrom(arr: JSONArray?, pick: Int): String {
        if (arr == null || arr.length() == 0) return ""
        val i = if (pick < 0) arr.length() - 1 else minOf(pick, arr.length() - 1)
        return fixUrl(arr.optJSONObject(i)?.optString("url"))
    }
    fun videoThumb(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
    fun videoThumbLarge(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    private fun anyLong(o: JSONObject, key: String): Long {
        val v = o.opt(key) ?: return 0
        return when (v) {
            is Number -> v.toLong()
            is String -> v.replace(Regex("[^0-9]"), "").toLongOrNull() ?: 0
            else -> 0
        }
    }
    private fun viewsText(o: JSONObject, key: String = "viewCount"): String {
        val v = o.opt(key) ?: return ""
        if (v is Number) return Fmt.views(v.toLong())
        val s = v.toString()
        if (s.isEmpty() || s == "null") return ""
        val digits = s.replace(",", "")
        return if (digits.all { it.isDigit() }) Fmt.views(digits.toLong()) else s
    }

    // ---- Invidious items --------------------------------------------------
    private fun parseInvItem(o: JSONObject): Item? {
        return when (o.optString("type", "video")) {
            "video", "shortVideo", "" -> {
                val id = o.optString("videoId"); if (id.isEmpty()) return null
                Item(
                    Kind.VIDEO, id, o.optString("title"), o.optString("author"), o.optString("authorId"),
                    videoThumb(id), Fmt.duration(o.optLong("lengthSeconds", 0)),
                    if (o.has("viewCount")) Fmt.views(o.optLong("viewCount", 0)) else "",
                    o.optString("publishedText")
                )
            }
            "channel" -> Item(
                Kind.CHANNEL, o.optString("authorId"), o.optString("author"), o.optString("author"),
                o.optString("authorId"), thumbFrom(o.optJSONArray("authorThumbnails"), 2),
                "", if (o.has("subCount")) Fmt.compact(o.optLong("subCount")) + " subscribers" else ""
            )
            "playlist" -> Item(
                Kind.PLAYLIST, o.optString("playlistId"), o.optString("title"), o.optString("author"),
                o.optString("authorId"), fixUrl(o.optString("playlistThumbnail")), o.optInt("videoCount", 0).toString(), "", ""
            )
            else -> null
        }
    }

    private fun parseInvList(arr: JSONArray?): List<Item> {
        val out = ArrayList<Item>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            parseInvItem(o)?.let { out.add(it) }
        }
        return out
    }

    fun trending(type: String?): List<Item> {
        if (LocalInstance.enabled) {
            try { val l = LocalInstance.trending(type); if (l.isNotEmpty()) return l } catch (e: Exception) {}
        }
        val q = if (type.isNullOrEmpty()) "api/v1/trending" else "api/v1/trending?type=$type"
        return parseInvList(JSONArray(inv(q)))
    }

    fun popular(): List<Item> {
        if (LocalInstance.enabled) {
            try { val l = LocalInstance.trending(null); if (l.isNotEmpty()) return l } catch (e: Exception) {}
        }
        return parseInvList(JSONArray(inv("api/v1/popular")))
    }

    // ---- search (yt-api) --------------------------------------------------
    fun search(query: String, token: String?, f: SearchFilters): Page<Item> {
        val plain = f.sort == "relevance" && f.date.isEmpty() && f.duration.isEmpty() && f.type.isEmpty()
        if (LocalInstance.enabled && plain) {
            try { val p = LocalInstance.search(query, token); if (p.items.isNotEmpty()) return p } catch (e: Exception) {}
        }
        return searchRapid(query, token, f)
    }

    private fun searchRapid(query: String, token: String?, f: SearchFilters): Page<Item> {
        val base = "search?query=${enc(query)}" +
            (if (token.isNullOrEmpty()) "&page=1" else "&token=${enc(token)}") +
            "&sort_by=${f.sort}&upload_date=${f.date}&duration=${f.duration}&type=${f.type}&features="
        val o = rapid(base)
        val data = o.optJSONArray("data") ?: JSONArray()
        val out = ArrayList<Item>()
        for (i in 0 until data.length()) {
            val it = data.optJSONObject(i) ?: continue
            when (it.optString("type")) {
                "channel" -> out.add(
                    Item(
                        Kind.CHANNEL, it.optString("channelId"), it.optString("channelTitle"),
                        it.optString("channelTitle"), it.optString("channelId"),
                        thumbFrom(it.optJSONArray("thumbnail"), 1),
                        "", (it.optString("subscriberCount").ifEmpty { "No" }) + " subscribers"
                    )
                )
                "playlist" -> {
                    val n = it.optInt("videoCount", 0)
                    out.add(
                        Item(
                            Kind.PLAYLIST, it.optString("playlistId"), it.optString("title"),
                            it.optString("channelTitle"), it.optString("channelId"),
                            thumbFrom(it.optJSONArray("thumbnail"), 0), if (n == 0) "50+" else n.toString()
                        )
                    )
                }
                "video", "shorts" -> {
                    val id = it.optString("videoId"); if (id.isEmpty()) continue
                    val thumb = thumbFrom(it.optJSONArray("thumbnail"), 0).ifEmpty { videoThumb(id) }
                    out.add(
                        Item(
                            Kind.VIDEO, id, it.optString("title"), it.optString("channelTitle"),
                            it.optString("channelId"), thumb, it.optString("lengthText"),
                            viewsText(it), it.optString("publishedTimeText")
                        )
                    )
                }
                else -> {}
            }
        }
        val next = if (o.has("continuation") && !o.isNull("continuation")) o.optString("continuation") else ""
        return Page(out, next)
    }

    fun suggestions(q: String): List<String> {
        val a = JSONArray(http(Config.SUGGEST_URL + enc(q)))
        val out = ArrayList<String>()
        for (i in 0 until a.length()) out.add(a.optString(i))
        return out
    }

    // ---- video ------------------------------------------------------------
    fun videoInfo(id: String): VideoInfo {
        if (LocalInstance.enabled) {
            try { return LocalInstance.videoInfo(id) } catch (e: Exception) {}
        }
        try {
            val d = rapid("video/info?extend=1&geo=US&id=$id")
            val rel = ArrayList<Item>()
            val ra = d.optJSONObject("relatedVideos")?.optJSONArray("data")
            if (ra != null) for (i in 0 until ra.length()) {
                val r = ra.optJSONObject(i) ?: continue
                val vid = r.optString("videoId"); if (vid.isEmpty()) continue
                rel.add(
                    Item(
                        Kind.VIDEO, vid, r.optString("title"), r.optString("channelTitle"), r.optString("channelId"),
                        thumbFrom(r.optJSONArray("thumbnail"), 0).ifEmpty { videoThumb(vid) },
                        r.optString("lengthText"), viewsText(r), r.optString("publishedTimeText")
                    )
                )
            }
            if (d.optString("title").isEmpty()) throw ApiException("No video data")
            return VideoInfo(
                id, d.optString("title"), d.optString("channelTitle"), d.optString("channelId"),
                thumbFrom(d.optJSONArray("channelThumbnail"), 0), anyLong(d, "viewCount"), anyLong(d, "likeCount"),
                d.optString("description"), d.optString("publishDate", d.optString("publishedAt", d.optString("published"))),
                d.optString("subscriberCountText"), rel, d.optBoolean("allowRatings", true)
            )
        } catch (e: Exception) {
            return videoInfoInvidious(id)
        }
    }

    private fun videoInfoInvidious(id: String): VideoInfo {
        val d = JSONObject(inv("api/v1/videos/$id"))
        val rel = ArrayList<Item>()
        val ra = d.optJSONArray("recommendedVideos")
        if (ra != null) for (i in 0 until ra.length()) {
            val r = ra.optJSONObject(i) ?: continue
            val vid = r.optString("videoId"); if (vid.isEmpty()) continue
            rel.add(
                Item(
                    Kind.VIDEO, vid, r.optString("title"), r.optString("author"), r.optString("authorId"),
                    videoThumb(vid), Fmt.duration(r.optLong("lengthSeconds")),
                    if (r.has("viewCount")) Fmt.views(r.optLong("viewCount")) else r.optString("viewCountText"), ""
                )
            )
        }
        return VideoInfo(
            id, d.optString("title"), d.optString("author"), d.optString("authorId"),
            thumbFrom(d.optJSONArray("authorThumbnails"), 1), d.optLong("viewCount"), d.optLong("likeCount"),
            d.optString("description"), d.optString("publishedText"), d.optString("subCountText"), rel,
            d.optBoolean("allowRatings", true)
        )
    }

    fun streams(id: String): List<Stream> {
        if (LocalInstance.enabled) {
            try { val l = LocalInstance.streams(id); if (l.isNotEmpty()) return l } catch (e: Exception) {}
        }
        val out = ArrayList<Stream>()
        try {
            val d = rapid("dl?cgeo=US&id=$id")
            val f = d.optJSONArray("formats")
            if (f != null) for (i in 0 until f.length()) {
                val o = f.optJSONObject(i) ?: continue
                val u = o.optString("url"); if (u.isEmpty()) continue
                val mime = o.optString("mimeType")
                if (mime.isNotEmpty() && !mime.startsWith("video")) continue
                out.add(Stream(u, o.optString("qualityLabel").ifEmpty { "Auto" }, mime))
            }
        } catch (_: Exception) {}
        if (out.isEmpty()) {
            // Fallback: Invidious progressive streams
            val d = JSONObject(inv("api/v1/videos/$id"))
            val f = d.optJSONArray("formatStreams")
            if (f != null) for (i in 0 until f.length()) {
                val o = f.optJSONObject(i) ?: continue
                val u = o.optString("url"); if (u.isEmpty()) continue
                out.add(Stream(u, o.optString("qualityLabel").ifEmpty { "Auto" }, o.optString("type")))
            }
        }
        if (out.isEmpty()) throw ApiException("No playable streams were returned for this video")
        return out
    }

    fun dislikes(id: String): Long {
        val o = JSONObject(http(Config.DISLIKE_URL + id))
        return o.optLong("dislikes", -1)
    }

    // ---- comments (Invidious) ---------------------------------------------
    fun comments(videoId: String, continuation: String): CommentPage {
        if (LocalInstance.enabled) {
            try { return LocalInstance.comments(videoId, continuation) } catch (e: Exception) {}
        }
        val q = "api/v1/comments/$videoId" + if (continuation.isEmpty()) "" else "?continuation=${enc(continuation)}"
        val o = JSONObject(inv(q))
        val arr = o.optJSONArray("comments") ?: JSONArray()
        val out = ArrayList<Comment>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val rep = c.optJSONObject("replies")
            out.add(
                Comment(
                    c.optString("author"), c.optString("authorId"),
                    thumbFrom(c.optJSONArray("authorThumbnails"), 0),
                    c.optString("content"), c.optString("publishedText"), c.optLong("likeCount"),
                    c.optBoolean("authorIsChannelOwner"), c.optBoolean("isPinned"),
                    rep?.optInt("replyCount") ?: 0, rep?.optString("continuation") ?: ""
                )
            )
        }
        return CommentPage(o.optLong("commentCount", 0), out, o.optString("continuation"))
    }

    // ---- channels (Invidious) ---------------------------------------------
    fun channel(id: String): ChannelInfo {
        if (LocalInstance.enabled) {
            try { return LocalInstance.channel(id) } catch (e: Exception) {}
        }
        val o = JSONObject(inv("api/v1/channels/$id"))
        val joined = o.optLong("joined", 0)
        val joinedText = if (joined > 0)
            java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).format(java.util.Date(joined * 1000)) else ""
        val banners = o.optJSONArray("authorBanners")
        return ChannelInfo(
            o.optString("authorId", id), o.optString("author"),
            thumbFrom(o.optJSONArray("authorThumbnails"), 3).ifEmpty { thumbFrom(o.optJSONArray("authorThumbnails"), -1) },
            // second-largest banner is wide enough for a phone and lighter to load
            thumbFrom(banners, if (banners != null && banners.length() > 2) 2 else -1),
            if (o.has("subCount")) Fmt.compact(o.optLong("subCount")) else "",
            o.optString("description"), joinedText,
            if (o.has("totalViews") && o.optLong("totalViews") > 0) Fmt.grouped(o.optLong("totalViews")) else ""
        )
    }

    fun channelVideos(id: String, sort: String, cont: String): Page<Item> {
        if (LocalInstance.enabled) {
            try { return LocalInstance.channelVideos(id, sort, cont) } catch (e: Exception) {}
        }
        val q = "api/v1/channels/$id/videos?sort_by=$sort" + if (cont.isEmpty()) "" else "&continuation=${enc(cont)}"
        return parseVideoPage(inv(q), "videos")
    }

    fun channelPlaylists(id: String, cont: String): Page<Item> {
        if (LocalInstance.enabled) {
            try { return LocalInstance.channelPlaylists(id, cont) } catch (e: Exception) {}
        }
        val q = "api/v1/channels/$id/playlists" + if (cont.isEmpty()) "" else "?continuation=${enc(cont)}"
        return parseVideoPage(inv(q), "playlists")
    }

    private fun parseVideoPage(body: String, key: String): Page<Item> {
        val t = body.trim()
        if (t.startsWith("[")) return Page(parseInvList(JSONArray(t)), "")
        val o = JSONObject(t)
        return Page(parseInvList(o.optJSONArray(key)), o.optString("continuation"))
    }

    /** [token] is "" for the first page; otherwise a continuation token (local) or page number (Invidious). */
    fun playlist(id: String, token: String): Pair<PlaylistInfo, String> {
        if (LocalInstance.enabled && (token.isEmpty() || token.toIntOrNull() == null)) {
            try { return LocalInstance.playlist(id, token) } catch (e: Exception) { if (token.isNotEmpty()) throw e }
        }
        val page = token.toIntOrNull() ?: 1
        val o = JSONObject(inv("api/v1/playlists/$id?page=$page"))
        val vids = ArrayList<Item>()
        val a = o.optJSONArray("videos")
        if (a != null) for (i in 0 until a.length()) {
            val v = a.optJSONObject(i) ?: continue
            val vid = v.optString("videoId"); if (vid.isEmpty()) continue
            vids.add(
                Item(
                    Kind.VIDEO, vid, v.optString("title"), v.optString("author"), v.optString("authorId"),
                    videoThumb(vid), Fmt.duration(v.optLong("lengthSeconds"))
                )
            )
        }
        val info = PlaylistInfo(
            id, o.optString("title"), o.optString("author"), o.optString("authorId"),
            o.optInt("videoCount", vids.size), vids
        )
        return Pair(info, if (vids.size >= 100) (page + 1).toString() else "")
    }
}
