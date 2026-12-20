package com.ytm15.app

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Comments / replies page (comntpage.js + renderCommentSection). */
class CommentsScreen(private val videoId: String, private val token: String) : Screen() {
    override val title get() = if (token.isEmpty()) "Comments" else "Replies"
    private lateinit var feed: Feed
    private var next = ""
    private var loadingMore = false

    override fun createView(): View {
        feed = Feed(ctx)
        feed.onNearEnd = { if (next.isNotEmpty() && !loadingMore) load(next) }
        load(token)
        return feed.scroll
    }

    private fun load(cont: String) {
        loadingMore = true
        feed.loading()
        task({ Api.comments(videoId, cont) }, { page ->
            loadingMore = false
            feed.removeLoader()
            if (page.comments.isEmpty() && cont == token) feed.empty("No comments")
            for (c in page.comments) feed.addKeepLoader(row(c))
            next = page.continuation
        }, {
            loadingMore = false
            if (cont == token) feed.error(it.message ?: "Comments are unavailable") { feed.clear(); load(token) }
            else { feed.removeLoader(); next = "" }
        })
    }

    private fun row(c: Comment): View {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(ctx.dp(16), ctx.dp(12), ctx.dp(16), ctx.dp(12))
        }
        r.addView(Ui.avatar(ctx, c.avatar, 40).also {
            it.setOnClickListener { if (c.authorId.isNotEmpty()) nav.push(ChannelScreen(c.authorId, c.author)) }
        })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(12), 0, 0, 0) }
        if (c.pinned) col.addView(Ui.text(ctx, "\uD83D\uDCCC Pinned", 11f, Skin.subtext).apply { setPadding(0, 0, 0, ctx.dp(2)) })
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val nameView = Ui.text(ctx, c.author, 13f, if (c.isOwner) 0xFFFFFFFF.toInt() else Skin.text, true, 1)
        if (c.isOwner) {
            nameView.setPadding(ctx.dp(6), ctx.dp(2), ctx.dp(6), ctx.dp(2))
            nameView.background = Ui.rect(0xFF909090.toInt(), ctx.dpf(8f))
        }
        head.addView(nameView)
        head.addView(Ui.text(ctx, "  " + c.published, 12f, Skin.subtext, false, 1))
        col.addView(head)
        col.addView(Ui.text(ctx, c.text, 14f, Skin.text).apply { setPadding(0, ctx.dp(4), 0, ctx.dp(4)); setLineSpacing(0f, 1.15f) })
        val foot = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        foot.addView(Ui.icon(ctx, R.drawable.ic_comment_like, 18, Skin.subtext))
        foot.addView(Ui.text(ctx, if (c.likes > 0) " " + Fmt.compact(c.likes) else "", 12f, Skin.subtext))
        if (c.replyCount > 0 && c.replyToken.isNotEmpty() && token.isEmpty()) {
            foot.addView(Ui.text(ctx, "     " + c.replyCount + (if (c.replyCount == 1) " reply" else " replies"), 12f, Skin.link, true).apply {
                setOnClickListener { nav.push(CommentsScreen(videoId, c.replyToken)) }
            })
        }
        col.addView(foot)
        r.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        return r
    }
}
