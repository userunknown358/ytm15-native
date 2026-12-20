package com.ytm15.app

import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Watch page (watch.js): player, metadata, actions, owner row, description, comments entry, related videos. */
class WatchScreen(
    private var item: Item,
    private val queue: List<Item>? = null,
    private val queueIndex: Int = (queue?.indexOfFirst { it.id == item.id } ?: -1)
) : Screen() {
    override val headerMode = HeaderMode.NONE

    private lateinit var root: LinearLayout
    private lateinit var player: PlayerView
    private lateinit var details: ScrollView
    private lateinit var col: LinearLayout
    private var info: VideoInfo? = null
    private var fs = false
    private var related: List<Item> = emptyList()

    override fun createView(): View {
        player = PlayerView(ctx)
        root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Skin.pageBg) }
        // Keep 16:9 by wrapping the player in an aspect frame
        val frame = AspectFrame(ctx)
        frame.addView(player, FrameLayout.LayoutParams(MATCH, MATCH))
        playerFrame = frame
        root.addView(frame, LinearLayout.LayoutParams(MATCH, WRAP))

        details = ScrollView(ctx).apply { setBackgroundColor(Skin.pageBg) }
        col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        details.addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(details, LinearLayout.LayoutParams(MATCH, 0, 1f))

        player.setPoster(Api.videoThumbLarge(item.id))
        player.onFullscreen = { toggleFullscreen() }
        player.onPrev = { goPrev() }
        player.onNext = { goNext() }
        player.onEnded = { if (Prefs.autoplayNext) goNext() }
        player.setNavEnabled(prevTarget() != null, nextTarget() != null)

        col.addView(Ui.spinner(ctx))
        loadAll()
        return root
    }

    private lateinit var playerFrame: AspectFrame

    private fun loadAll() {
        task({ Api.streams(item.id) }, { player.load(it) }, { player.showError(Feed.friendly(it.message ?: "")) })
        task({ Api.videoInfo(item.id) }, { v ->
            info = v
            related = v.related
            player.setNavEnabled(prevTarget() != null, nextTarget() != null)
            Prefs.addHistory(Item(Kind.VIDEO, item.id, v.title, v.channel, v.channelId, Api.videoThumb(item.id)))
            buildDetails(v)
        }, { e ->
            col.removeAllViews()
            col.addView(Ui.errorBox(ctx, Feed.friendly(e.message ?: "")) { col.removeAllViews(); col.addView(Ui.spinner(ctx)); loadAll() })
        })
    }

    private fun nextTarget(): Item? {
        if (queue != null && queueIndex >= 0 && queueIndex + 1 < queue.size) return queue[queueIndex + 1]
        return related.firstOrNull { it.id != item.id }
    }

    private fun prevTarget(): Item? =
        if (queue != null && queueIndex > 0) queue[queueIndex - 1] else null

    private fun goNext() {
        val n = nextTarget() ?: return
        player.pause()
        val idx = if (queue != null && queueIndex >= 0 && queueIndex + 1 < queue.size) queueIndex + 1 else -1
        nav.push(WatchScreen(n, if (idx >= 0) queue else null, idx))
    }

    private fun goPrev() {
        val p = prevTarget()
        if (p != null) { player.pause(); nav.push(WatchScreen(p, queue, queueIndex - 1)) } else nav.back()
    }

    private fun toggleFullscreen() {
        fs = !fs
        nav.setFullscreen(fs)
        player.isFullscreen = fs
        details.visibility = if (fs) View.GONE else View.VISIBLE
        val lp = playerFrame.layoutParams as LinearLayout.LayoutParams
        if (fs) { lp.height = 0; lp.weight = 1f } else { lp.height = WRAP; lp.weight = 0f }
        playerFrame.layoutParams = lp
        playerFrame.fullscreenMode = fs
        playerFrame.requestLayout()
    }

    override fun onBackPressed(): Boolean {
        if (fs) { toggleFullscreen(); return true }
        return false
    }

    override fun onPause() { player.pause() }
    override fun onDestroy() { player.release() }

    private fun buildDetails(v: VideoInfo) {
        col.removeAllViews()
        val old = Skin.old
        val pad = ctx.dp(16)

        // title + stats
        val meta = Ui.contentCard(ctx)
        val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, ctx.dp(14), pad, ctx.dp(8)) }
        t.addView(Ui.text(ctx, v.title, 18f, Skin.text, !old).apply { if (old) typeface = Ui.light; setLineSpacing(0f, 1.1f) })
        val stat = if (Prefs.formatCounts) Fmt.compact(v.views) + " views" else Fmt.views(v.views)
        t.addView(Ui.text(ctx, stat, 13f, Skin.subtext).apply { setPadding(0, ctx.dp(4), 0, 0) })
        meta.addView(t)

        // actions
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.dp(4), 0, ctx.dp(4), ctx.dp(4)) }
        fun count(n: Long) = if (Prefs.formatCounts) Fmt.compact(n) else Fmt.grouped(n)
        val likeLabel = if (v.allowRatings && v.likes > 0) count(v.likes) else "Like"
        val likeBtn = actionButton(R.drawable.ic_like, likeLabel) { nav.toast("Likes need a signed-in account, which this client doesn't have") }
        val dislikeBtn = actionButton(R.drawable.ic_dislike, "") { nav.toast("Dislikes need a signed-in account, which this client doesn't have") }
        actions.addView(likeBtn.first)
        actions.addView(dislikeBtn.first)
        if (v.allowRatings) task({ Api.dislikes(item.id) }, { n -> if (n >= 0) dislikeBtn.second.text = count(n) })
        actions.addView(actionButton(R.drawable.ic_share, "Share") { nav.share("https://youtu.be/${item.id}") }.first)
        if (Prefs.showSaveButton) {
            val saveItem = Item(Kind.VIDEO, item.id, v.title, v.channel, v.channelId, Api.videoThumb(item.id))
            actions.addView(actionButton(R.drawable.ic_save, if (Prefs.isSaved(item.id)) "Saved" else "Save") {
                val added = Prefs.saveToLibrary(saveItem)
                nav.toast(if (added) "Saved to library" else "Removed from library")
            }.first)
        }
        if (Prefs.showDownloadButton) {
            actions.addView(actionButton(R.drawable.ic_download, "Download") {
                task({ Api.streams(item.id) }, { s ->
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.last().url)))
                }, { nav.toast("Couldn't get a download link") })
            }.first)
        }
        meta.addView(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(actions) })
        col.addView(meta)

        // owner row
        val owner = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, ctx.dp(10), pad, ctx.dp(10))
            background = Ui.ripple(null)
            setOnClickListener { if (v.channelId.isNotEmpty()) nav.push(ChannelScreen(v.channelId, v.channel)) }
        }
        owner.addView(Ui.avatar(ctx, v.channelThumb, 40))
        val oc = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(12), 0, ctx.dp(8), 0) }
        oc.addView(Ui.text(ctx, v.channel, 15f, Skin.text, true, 1))
        if (v.subscribers.isNotEmpty()) oc.addView(Ui.text(ctx, v.subscribers, 12f, Skin.subtext, false, 1))
        owner.addView(oc, LinearLayout.LayoutParams(0, WRAP, 1f))
        val subHolder = FrameLayout(ctx)
        fun drawSub() {
            subHolder.removeAllViews()
            val on = Prefs.isSubscribed(v.channelId)
            subHolder.addView(Ui.button(ctx, if (on) "Subscribed" else "Subscribe", if (on) Ui.ButtonStyle.FLAT else Ui.ButtonStyle.BRAND) {
                val now = Prefs.toggleSubscription(Item(Kind.CHANNEL, v.channelId, v.channel, v.channel, v.channelId, v.channelThumb))
                nav.toast(if (now) "Subscribed" else "Unsubscribed"); drawSub()
            })
        }
        drawSub()
        owner.addView(subHolder)
        val ownerWrap = if (old) Ui.contentCard(ctx).also { it.addView(owner) } else Ui.withBottomBorder(ctx, owner)
        col.addView(ownerWrap)

        // description
        if (v.description.isNotBlank()) {
            val d = Ui.text(ctx, (if (v.published.isNotEmpty()) "Published ${v.published}\n\n" else "") + v.description, 14f, Skin.text, false, 3)
            d.setPadding(pad, ctx.dp(12), pad, ctx.dp(12)); d.setLineSpacing(0f, 1.2f)
            var open = false
            d.setOnClickListener { open = !open; d.maxLines = if (open) Int.MAX_VALUE else 3 }
            col.addView(if (old) Ui.contentCard(ctx).also { it.addView(d) } else Ui.withBottomBorder(ctx, d))
        }

        // comments entry
        val cm = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, ctx.dp(14), pad, ctx.dp(14))
            background = Ui.ripple(null)
            setOnClickListener { nav.push(CommentsScreen(item.id, "")) }
        }
        val cmHead = Ui.text(ctx, "Comments", 15f, Skin.text, true)
        cm.addView(cmHead)
        val preview = Ui.text(ctx, "Tap to read comments", 13f, Skin.subtext, false, 2).apply { setPadding(0, ctx.dp(6), 0, 0) }
        cm.addView(preview)
        task({ Api.comments(item.id, "") }, { page ->
            if (page.total > 0) cmHead.text = "Comments \u2022 " + (if (Prefs.formatCounts) Fmt.compact(page.total) else Fmt.grouped(page.total))
            preview.text = page.comments.firstOrNull()?.text?.replace("\n", " ") ?: "No comments"
        }, { preview.text = "Comments are unavailable" })
        col.addView(if (old) Ui.contentCard(ctx).also { it.addView(cm) } else Ui.withBottomBorder(ctx, cm))

        // up next + related
        val next = nextTarget()
        if (next != null) {
            col.addView(Ui.shelfHeader(ctx, "Up next"))
            col.addView(MediaViews.compact(ctx, nav, next))
        }
        col.addView(Ui.shelfHeader(ctx, "Related videos"))
        for (r in related) if (r.id != next?.id) col.addView(MediaViews.compact(ctx, nav, r))
    }

    /** returns the button view plus its text label so counts can be updated later */
    private fun actionButton(icon: Int, label: String, onClick: () -> Unit): Pair<View, TextView> {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
            background = Ui.ripple(null)
            setOnClickListener { onClick() }
        }
        row.addView(Ui.icon(ctx, icon, 24, if (Skin.dark) 0xFFB0B0B0.toInt() else 0xFF606060.toInt()))
        val t = Ui.text(ctx, label, 13f, Skin.subtext, true).apply { setPadding(ctx.dp(6), 0, 0, 0) }
        row.addView(t)
        return Pair(row, t)
    }
}
