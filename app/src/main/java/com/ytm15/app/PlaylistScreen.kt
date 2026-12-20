package com.ytm15.app

import android.view.View
import android.widget.LinearLayout

class PlaylistScreen(private val id: String, override val title: String) : Screen() {
    private lateinit var feed: Feed
    private val videos = ArrayList<Item>()
    private var next = ""
    private var loadingMore = false

    override fun createView(): View {
        feed = Feed(ctx)
        feed.onNearEnd = { if (next.isNotEmpty() && !loadingMore) loadPage(next) }
        loadPage("")
        return feed.scroll
    }

    private fun loadPage(token: String) {
        loadingMore = true
        feed.loading()
        task({ Api.playlist(id, token) }, { (info, nextPage) ->
            loadingMore = false
            feed.removeLoader()
            if (token.isEmpty()) {
                val head = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(12))
                }
                head.addView(Ui.text(ctx, info.title, 20f, Skin.text, true))
                head.addView(Ui.text(ctx, "${info.author} \u2022 ${info.count} videos", 14f, Skin.subtext).apply { setPadding(0, ctx.dp(4), 0, 0) })
                if (info.videos.isNotEmpty()) {
                    head.addView(Ui.button(ctx, "Play all", Ui.ButtonStyle.BRAND) {
                        nav.push(WatchScreen(info.videos[0], videos))
                    }.apply { layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = ctx.dp(12) } })
                }
                feed.addKeepLoader(if (Skin.old) Ui.withBottomBorder(ctx, head) else head)
            }
            val start = videos.size
            videos.addAll(info.videos)
            info.videos.forEachIndexed { i, v ->
                feed.addKeepLoader(MediaViews.compact(ctx, nav, v) { nav.push(WatchScreen(v, videos, start + i)) })
            }
            next = nextPage
            if (videos.isEmpty()) feed.empty("This playlist is empty")
        }, {
            loadingMore = false
            if (token.isEmpty()) feed.error(it.message ?: "") { feed.clear(); loadPage("") } else { feed.removeLoader(); next = "" }
        })
    }
}
