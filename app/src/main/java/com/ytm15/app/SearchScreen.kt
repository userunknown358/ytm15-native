package com.ytm15.app

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Search results (search.js) with the sort / date / type / duration filters. */
class SearchScreen(private val query: String) : Screen() {
    override val title = query
    override val headerMode = HeaderMode.SEARCH_RESULTS

    private val filters = SearchFilters()
    private lateinit var feed: Feed
    private var next = ""
    private var loadingMore = false
    private var generation = 0

    override fun createView(): View {
        feed = Feed(ctx)
        feed.onNearEnd = { if (next.isNotEmpty() && !loadingMore) loadMore() }
        start()
        return feed.scroll
    }

    private fun filterBar(): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(ctx.dp(8), ctx.dp(4), ctx.dp(8), ctx.dp(4))
        }
        row.addView(Ui.button(ctx, "Filters", Ui.ButtonStyle.FLAT) { chooseFilter() })
        return row
    }

    private fun chooseFilter() {
        Ui.listDialog(ctx, "Filter results", listOf("Sort by", "Upload date", "Type", "Duration")) { which ->
            when (which) {
                0 -> pick("Sort by", listOf("Relevance", "Rating", "Upload date", "View count"), listOf("relevance", "rating", "date", "views"), filters.sort) { filters.sort = it }
                1 -> pick("Upload date", listOf("Any time", "Last hour", "Today", "This week", "This month", "This year"), listOf("", "hour", "today", "week", "month", "year"), filters.date) { filters.date = it }
                2 -> pick("Type", listOf("All", "Video", "Channel", "Playlist", "Movie"), listOf("", "video", "channel", "playlist", "movie"), filters.type) { filters.type = it }
                else -> pick("Duration", listOf("Any", "Under 4 minutes", "4-20 minutes", "Over 20 minutes"), listOf("", "short", "medium", "long"), filters.duration) { filters.duration = it }
            }
        }
    }

    private fun pick(title: String, labels: List<String>, values: List<String>, current: String, set: (String) -> Unit) {
        Ui.listDialog(ctx, title, labels, values.indexOf(current).coerceAtLeast(0)) { set(values[it]); start() }
    }

    private fun start() {
        generation++
        next = ""
        feed.clear()
        feed.addKeepLoader(filterBar())
        feed.loading()
        val gen = generation
        task({ Api.search(query, null, filters) }, { page ->
            if (gen != generation) return@task
            feed.removeLoader()
            if (page.items.isEmpty()) feed.empty("No results found")
            for (item in page.items) feed.addKeepLoader(MediaViews.compact(ctx, nav, item))
            next = page.next
        }, { if (gen == generation) feed.error(it.message ?: "") { start() } })
    }

    private fun loadMore() {
        loadingMore = true
        val gen = generation
        feed.loading()
        task({ Api.search(query, next, filters) }, { page ->
            loadingMore = false
            if (gen != generation) return@task
            feed.removeLoader()
            for (item in page.items) feed.addKeepLoader(MediaViews.compact(ctx, nav, item))
            next = page.next
        }, {
            loadingMore = false
            next = ""
            feed.removeLoader()
        })
    }
}
