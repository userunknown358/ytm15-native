package com.ytm15.app

import org.json.JSONObject

enum class Kind { VIDEO, CHANNEL, PLAYLIST }

/** One list entry: a video, channel or playlist (replaces the ad-hoc compMediaItem* globals of the web client). */
data class Item(
    val kind: Kind,
    val id: String,
    val title: String,
    val author: String = "",
    val authorId: String = "",
    val thumb: String = "",
    val length: String = "",   // "3:45" for videos, video count for playlists
    val views: String = "",    // "1.2M views" / "12K subscribers"
    val published: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind.name); put("id", id); put("title", title); put("author", author)
        put("authorId", authorId); put("thumb", thumb); put("length", length)
        put("views", views); put("published", published)
    }

    companion object {
        fun fromJson(o: JSONObject): Item = Item(
            try { Kind.valueOf(o.optString("kind", "VIDEO")) } catch (e: Exception) { Kind.VIDEO },
            o.optString("id"), o.optString("title"), o.optString("author"), o.optString("authorId"),
            o.optString("thumb"), o.optString("length"), o.optString("views"), o.optString("published")
        )
    }
}

data class Comment(
    val author: String, val authorId: String, val avatar: String, val text: String,
    val published: String, val likes: Long, val isOwner: Boolean, val pinned: Boolean,
    val replyCount: Int, val replyToken: String
)

data class CommentPage(val total: Long, val comments: List<Comment>, val continuation: String)

data class Stream(val url: String, val label: String, val mime: String, val audioUrl: String = "", val ua: String = "")

data class VideoInfo(
    val id: String,
    val title: String,
    val channel: String,
    val channelId: String,
    val channelThumb: String,
    val views: Long,
    val likes: Long,
    val description: String,
    val published: String,
    val subscribers: String,
    val related: List<Item>,
    val allowRatings: Boolean
)

data class ChannelInfo(
    val id: String, val name: String, val avatar: String, val banner: String,
    val subs: String, val description: String, val joined: String, val totalViews: String
)

data class Page<T>(val items: List<T>, val next: String)

data class PlaylistInfo(val id: String, val title: String, val author: String, val authorId: String, val count: Int, val videos: List<Item>)

data class SearchFilters(
    var sort: String = "relevance",
    var date: String = "",
    var duration: String = "",
    var type: String = ""
)

object Fmt {
    fun compact(n: Long): String = when {
        n >= 1_000_000_000 -> trim(n / 1_000_000_000.0) + "B"
        n >= 1_000_000 -> trim(n / 1_000_000.0) + "M"
        n >= 1_000 -> trim(n / 1_000.0) + "K"
        else -> n.toString()
    }
    private fun trim(d: Double): String {
        val s = String.format(java.util.Locale.US, "%.1f", d)
        return if (s.endsWith(".0")) s.dropLast(2) else s
    }
    fun grouped(n: Long): String = java.text.NumberFormat.getInstance(java.util.Locale.US).format(n)
    fun duration(seconds: Long): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(java.util.Locale.US, "%d:%02d", m, s)
    }
    fun views(n: Long): String = grouped(n) + " views"
}
