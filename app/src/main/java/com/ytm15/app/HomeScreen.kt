package com.ytm15.app

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

/** Pivot screen: Home / Trending / Subscriptions / Account (see home.js). */
class HomeScreen(private val initialTab: Int = 0) : Screen() {
    override val headerMode = HeaderMode.HOME
    override val showBack = false
    override val tabs = listOf(
        TabSpec(R.drawable.ic_tab_home, "Home"),
        TabSpec(R.drawable.ic_tab_trending, "Trending"),
        TabSpec(R.drawable.ic_tab_subscriptions, "Subscriptions"),
        TabSpec(R.drawable.ic_tab_account, "Account")
    )
    private lateinit var holder: FrameLayout
    private val pages = HashMap<Int, View>()

    override fun createView(): View {
        holder = FrameLayout(ctx)
        pages.clear()
        selectedTab = initialTab
        showPage(selectedTab)
        return holder
    }

    override fun onTab(index: Int) { selectedTab = index; showPage(index) }

    fun selectTab(i: Int) { selectedTab = i; showPage(i); nav.requestHeaderRefresh() }

    override fun onResume() {
        // Library / subscriptions are local, so rebuild them whenever we return to this screen.
        if (selectedTab >= 2 && view != null) { pages.remove(selectedTab); showPage(selectedTab) }
    }

    private fun showPage(i: Int) {
        holder.removeAllViews()
        val v = pages.getOrPut(i) {
            when (i) {
                0 -> homePage()
                1 -> trendingPage()
                2 -> subsPage()
                else -> accountPage()
            }
        }
        holder.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ---- Home -------------------------------------------------------------------
    private fun homePage(): View {
        val feed = Feed(ctx)
        fun load() {
            feed.clear(); feed.loading()
            task({
                try { Api.trending(null) } catch (e: Exception) { Api.popular() }
            }, { items ->
                feed.removeLoader()
                if (items.isEmpty()) feed.empty("Nothing to show right now")
                for (item in items) feed.addKeepLoader(MediaViews.big(ctx, nav, item))
            }, { feed.error(it.message ?: "") { load() } })
        }
        load()
        return feed.scroll
    }

    // ---- Trending ---------------------------------------------------------------
    private fun trendingPage(): View {
        val feed = Feed(ctx)
        val types = listOf("Now" to "", "Music" to "music", "Gaming" to "gaming", "Movies" to "movies")
        var current = 0
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(4)) }
        val listCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun load() {
            listCol.removeAllViews()
            listCol.addView(Ui.spinner(ctx))
            val type = types[current].second
            task({ Api.trending(type) }, { items ->
                listCol.removeAllViews()
                if (items.isEmpty()) listCol.addView(Ui.message(ctx, "Nothing to show right now"))
                for (it in items) listCol.addView(MediaViews.compact(ctx, nav, it))
            }, { e ->
                listCol.removeAllViews()
                listCol.addView(Ui.errorBox(ctx, Feed.friendly(e.message ?: "")) { load() })
            })
        }
        fun drawChips() {
            chips.removeAllViews()
            types.forEachIndexed { i, t ->
                val sel = i == current
                val b = Ui.button(ctx, t.first, Ui.ButtonStyle.FLAT) { current = i; drawChips(); load() }
                b.setTextColor(if (sel) Skin.accent else Skin.subtext)
                chips.addView(b)
            }
        }
        val hs = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        feed.col.addView(hs)
        feed.col.addView(listCol)
        drawChips(); load()
        return feed.scroll
    }

    // ---- Subscriptions ----------------------------------------------------------
    private fun subsPage(): View {
        val feed = Feed(ctx)
        val subs = Prefs.subscriptions()
        if (subs.isEmpty()) {
            feed.col.addView(Ui.message(ctx, "Subscribe to channels and their latest videos will show up here."))
            return feed.scroll
        }
        // Channel strip
        val strip = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.dp(8), ctx.dp(12), ctx.dp(8), ctx.dp(8)) }
        for (c in subs) {
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(ctx.dp(6), 0, ctx.dp(6), 0)
                setOnClickListener { nav.openItem(c) }
            }
            cell.addView(Ui.avatar(ctx, c.thumb, 56))
            cell.addView(Ui.text(ctx, c.title, 12f, Skin.text, false, 1).apply {
                gravity = Gravity.CENTER; setPadding(0, ctx.dp(4), 0, 0); maxWidth = ctx.dp(72)
            })
            strip.addView(cell)
        }
        feed.col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        feed.col.addView(Ui.divider(ctx))

        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        feed.col.addView(list)
        for (c in subs.take(15)) {
            val section = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            list.addView(section)
            task({ Api.channelVideos(c.id, "newest", "").items.take(3) }, { vids ->
                if (vids.isNotEmpty()) {
                    section.addView(Ui.shelfHeader(ctx, c.title))
                    for (v in vids) section.addView(MediaViews.compact(ctx, nav, v))
                }
            })
        }
        return feed.scroll
    }

    // ---- Account / Library --------------------------------------------------------
    private fun accountPage(): View {
        val feed = Feed(ctx)
        val rows = listOf("Settings" to { nav.push(SettingsScreen()) }, "About" to { nav.push(AboutScreen()) })
        for ((label, act) in rows) {
            val r = Ui.text(ctx, label, 16f, Skin.text).apply {
                setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(16))
                background = Ui.ripple(null)
                setOnClickListener { act() }
            }
            feed.col.addView(r)
        }
        feed.col.addView(Ui.divider(ctx))

        val saved = Prefs.library()
        feed.col.addView(Ui.shelfHeader(ctx, "Saved videos", if (saved.isEmpty()) null else "${saved.size}"))
        if (saved.isEmpty()) feed.col.addView(Ui.text(ctx, "Videos you save will appear here.", 14f, Skin.subtext).apply { setPadding(ctx.dp(16), 0, ctx.dp(16), ctx.dp(16)) })
        for (it in saved) feed.col.addView(MediaViews.compact(ctx, nav, it))

        val hist = Prefs.history()
        feed.col.addView(Ui.shelfHeader(ctx, "History"))
        if (hist.isEmpty()) feed.col.addView(Ui.text(ctx, "Videos you watch will appear here.", 14f, Skin.subtext).apply { setPadding(ctx.dp(16), 0, ctx.dp(16), ctx.dp(16)) })
        else {
            for (it in hist.take(30)) feed.col.addView(MediaViews.compact(ctx, nav, it))
            feed.col.addView(Ui.button(ctx, "Clear history", Ui.ButtonStyle.GREY) {
                Prefs.clearHistory(); pages.remove(3); showPage(3)
            }.apply { layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(ctx.dp(16), ctx.dp(8), 0, ctx.dp(16)) } })
        }
        return feed.scroll
    }
}
