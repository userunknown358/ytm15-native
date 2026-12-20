package com.ytm15.app

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** Channel page (channel.js): banner, avatar, subscribe, Videos / Popular / Playlists / About. */
class ChannelScreen(private val channelId: String, override val title: String) : Screen() {
    private lateinit var feed: Feed
    private lateinit var body: LinearLayout
    private lateinit var tabRow: LinearLayout
    private var info: ChannelInfo? = null
    private var tab = 0
    private var next = ""
    private var loadingMore = false
    private var gen = 0
    private val tabNames = listOf("Videos", "Popular", "Playlists", "About")

    override fun createView(): View {
        feed = Feed(ctx)
        feed.onNearEnd = { if (next.isNotEmpty() && !loadingMore) loadMore() }
        body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        tabRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        loadChannel()
        return feed.scroll
    }

    private fun loadChannel() {
        feed.clear()
        feed.loading()
        task({ Api.channel(channelId) }, { ch ->
            info = ch
            feed.removeLoader()
            buildHeader(ch)
            feed.addKeepLoader(tabRow)
            feed.addKeepLoader(Ui.divider(ctx))
            feed.addKeepLoader(body)
            drawTabs()
            loadTab()
        }, { feed.error(it.message ?: "") { loadChannel() } })
    }

    private fun buildHeader(ch: ChannelInfo) {
        val old = Skin.old
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (old) Skin.cardBg else (if (Skin.dark) 0xFF212121.toInt() else 0xFFF8F8F8.toInt()))
        }
        if (ch.banner.isNotEmpty()) {
            val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            val frame = AspectFrame(ctx, 16f / 5f)
            frame.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            Images.load(img, ch.banner, 1000)
            box.addView(frame, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(12))
        }
        row.addView(Ui.avatar(ctx, ch.avatar, 64))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(14), 0, ctx.dp(8), 0) }
        col.addView(Ui.text(ctx, ch.name, 20f, Skin.text, true, 2))
        if (ch.subs.isNotEmpty()) col.addView(Ui.text(ctx, "${ch.subs} subscribers", 14f, Skin.subtext).apply { setPadding(0, ctx.dp(3), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        box.addView(row)

        val subBtnHolder = FrameLayout(ctx).apply { setPadding(ctx.dp(16), 0, ctx.dp(16), ctx.dp(12)) }
        fun drawSub() {
            subBtnHolder.removeAllViews()
            val subscribed = Prefs.isSubscribed(ch.id)
            val b = Ui.button(ctx, if (subscribed) "Subscribed" else "Subscribe",
                if (subscribed) Ui.ButtonStyle.GREY else Ui.ButtonStyle.BRAND) {
                val now = Prefs.toggleSubscription(Item(Kind.CHANNEL, ch.id, ch.name, ch.name, ch.id, ch.avatar))
                nav.toast(if (now) "Subscribed" else "Unsubscribed")
                drawSub()
            }
            subBtnHolder.addView(b, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.START))
        }
        drawSub()
        box.addView(subBtnHolder)
        feed.addKeepLoader(box)
    }

    private fun drawTabs() {
        tabRow.removeAllViews()
        tabNames.forEachIndexed { i, name ->
            val sel = i == tab
            val t = Ui.text(ctx, if (Skin.old) name else name.uppercase(), if (Skin.old) 16f else 13f,
                if (sel) Skin.text else Skin.subtext, true).apply {
                gravity = Gravity.CENTER
                setPadding(ctx.dp(8), ctx.dp(14), ctx.dp(8), ctx.dp(11))
                background = Ui.ripple(null)
                setOnClickListener { tab = i; drawTabs(); loadTab() }
            }
            val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            cell.addView(t, LinearLayout.LayoutParams(MATCH, WRAP))
            cell.addView(View(ctx).apply {
                setBackgroundColor(if (sel) (if (Skin.old) Skin.tabIndicator else Skin.accent) else 0x00000000)
            }, LinearLayout.LayoutParams(MATCH, ctx.dp(3)))
            tabRow.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
    }

    private fun loadTab() {
        gen++
        next = ""
        loadingMore = false
        body.removeAllViews()
        if (tab == 3) { showAbout(); return }
        body.addView(Ui.spinner(ctx))
        val g = gen
        val t = tab
        task({
            when (t) {
                0 -> Api.channelVideos(channelId, "newest", "")
                1 -> Api.channelVideos(channelId, "popular", "")
                else -> Api.channelPlaylists(channelId, "")
            }
        }, { page ->
            if (g != gen) return@task
            body.removeAllViews()
            if (page.items.isEmpty()) body.addView(Ui.message(ctx, "Nothing here yet"))
            for (item in page.items) body.addView(MediaViews.compact(ctx, nav, item))
            next = page.next
        }, {
            if (g != gen) return@task
            body.removeAllViews()
            body.addView(Ui.errorBox(ctx, Feed.friendly(it.message ?: "")) { loadTab() })
        })
    }

    private fun loadMore() {
        loadingMore = true
        val g = gen
        val t = tab
        val cont = next
        val spin = Ui.spinner(ctx)
        body.addView(spin)
        task({
            when (t) {
                0 -> Api.channelVideos(channelId, "newest", cont)
                1 -> Api.channelVideos(channelId, "popular", cont)
                else -> Api.channelPlaylists(channelId, cont)
            }
        }, { page ->
            loadingMore = false
            if (g != gen) return@task
            body.removeView(spin)
            for (item in page.items) body.addView(MediaViews.compact(ctx, nav, item))
            next = page.next
        }, { loadingMore = false; next = ""; body.removeView(spin) })
    }

    private fun showAbout() {
        val ch = info ?: return
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(16)) }
        col.addView(Ui.text(ctx, "Description", 16f, Skin.text, true))
        col.addView(Ui.text(ctx, ch.description.ifEmpty { "No description available." }, 14f, Skin.text).apply {
            setPadding(0, ctx.dp(8), 0, ctx.dp(16)); setLineSpacing(0f, 1.2f)
        })
        col.addView(Ui.text(ctx, "Stats", 16f, Skin.text, true))
        val stats = ArrayList<String>()
        if (ch.joined.isNotEmpty()) stats.add("Joined ${ch.joined}")
        if (ch.totalViews.isNotEmpty()) stats.add("${ch.totalViews} views")
        if (ch.subs.isNotEmpty()) stats.add("${ch.subs} subscribers")
        for (s in stats) col.addView(Ui.text(ctx, s, 14f, Skin.subtext).apply { setPadding(0, ctx.dp(6), 0, 0) })
        body.addView(col)
    }
}
