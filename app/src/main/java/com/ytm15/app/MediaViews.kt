package com.ytm15.app

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Native versions of renderMediaItem / renderCompactMediaItem from 2015ytm.js. */
object MediaViews {

    private fun byline(item: Item): String {
        val parts = ArrayList<String>()
        if (item.kind == Kind.CHANNEL) {
            if (item.views.isNotEmpty()) parts.add(item.views)
        } else {
            if (item.author.isNotEmpty()) parts.add(item.author)
            if (item.views.isNotEmpty() && item.kind == Kind.VIDEO) parts.add(item.views)
            if (item.published.isNotEmpty()) parts.add(item.published)
        }
        return parts.joinToString(" \u2022 ")
    }

    private fun durationBadge(ctx: Context, label: String, large: Boolean): TextView =
        Ui.text(ctx, label, 12f, 0xFFF1F1F1.toInt()).apply {
            setPadding(ctx.dp(4), ctx.dp(3), ctx.dp(4), ctx.dp(3))
            background = Ui.rect(0xCC000000.toInt(), if (Skin.old) 0f else ctx.dpf(1f), 0x66FFFFFF, 1)
            layoutParams = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply {
                val m = ctx.dp(if (large) 8 else 5); setMargins(m, m, m, m)
            }
        }

    private fun badgeFor(ctx: Context, item: Item, large: Boolean): View? = when (item.kind) {
        Kind.VIDEO -> if (item.length.isNotEmpty()) durationBadge(ctx, item.length, large) else null
        Kind.PLAYLIST -> if (item.length.isNotEmpty()) durationBadge(ctx, item.length + " \u25B6", large) else null
        else -> null
    }

    private fun openMenu(nav: Nav, item: Item) {
        val opts = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        if (item.kind == Kind.VIDEO) {
            val saved = Prefs.isSaved(item.id)
            opts.add(if (saved) "Remove from library" else "Save to library")
            acts.add {
                val added = Prefs.saveToLibrary(item)
                nav.toast(if (added) "Saved to library" else "Removed from library")
            }
            if (item.authorId.isNotEmpty()) {
                opts.add("Go to channel")
                acts.add { nav.openItem(Item(Kind.CHANNEL, item.authorId, item.author, item.author, item.authorId)) }
            }
            opts.add("Share")
            acts.add { nav.share("https://youtu.be/${item.id}") }
        } else if (item.kind == Kind.CHANNEL) {
            val sub = Prefs.isSubscribed(item.id)
            opts.add(if (sub) "Unsubscribe" else "Subscribe")
            acts.add {
                val now = Prefs.toggleSubscription(item)
                nav.toast(if (now) "Subscribed" else "Unsubscribed")
            }
            opts.add("Share"); acts.add { nav.share("https://www.youtube.com/channel/${item.id}") }
        } else {
            opts.add("Share"); acts.add { nav.share("https://www.youtube.com/playlist?list=${item.id}") }
        }
        Ui.listDialog(nav.context, null, opts) { acts[it]() }
    }

    private fun menuButton(ctx: Context, nav: Nav, item: Item): View =
        Ui.iconButton(ctx, R.drawable.v_more, Skin.subtext, "Menu") { openMenu(nav, item) }.apply {
            background = Ui.ripple(null)
            layoutParams = LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40))
            setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(8))
        }

    /** Big, full-width card (home feed). */
    fun big(ctx: Context, nav: Nav, item: Item): View {
        val old = Skin.old
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val thumbBox = AspectFrame(ctx)
        thumbBox.setBackgroundColor(0xFF000000.toInt())
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        thumbBox.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
        Images.load(img, if (item.kind == Kind.VIDEO) Api.videoThumbLarge(item.id) else item.thumb, 800)
        badgeFor(ctx, item, true)?.let { thumbBox.addView(it) }
        root.addView(thumbBox, LinearLayout.LayoutParams(MATCH, WRAP))

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(ctx.dp(if (old) 10 else 16), ctx.dp(12), ctx.dp(if (old) 2 else 6), ctx.dp(if (old) 10 else 14))
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(ctx, item.title, 16f, Skin.text, !old, 2).apply { if (old) typeface = Ui.light; setLineSpacing(0f, 1.1f) })
        col.addView(Ui.text(ctx, byline(item), 12f, Skin.subtext, false, 2).apply { setPadding(0, ctx.dp(4), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(menuButton(ctx, nav, item))
        root.addView(row)

        if (old) {
            val card = Ui.contentCard(ctx)
            card.addView(root)
            card.setOnClickListener { nav.openItem(item) }
            card.foreground = Ui.ripple(null)
            return card
        }
        root.background = Ui.ripple(null)
        root.setOnClickListener { nav.openItem(item) }
        return root
    }

    /** Thumbnail-left row (search, related, channel lists...). */
    fun compact(ctx: Context, nav: Nav, item: Item, showMenu: Boolean = true, onClick: (() -> Unit)? = null): View {
        val old = Skin.old
        val large = Prefs.largeCompactThumbs
        val tw = if (large) 160 else 124
        val th = if (large) 90 else 70
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(ctx.dp(if (old) 10 else 16), ctx.dp(if (large) 8 else 7), ctx.dp(if (old) 4 else 4), ctx.dp(if (large) 8 else 7))
        }
        val thumbBox = FrameLayout(ctx)
        thumbBox.setBackgroundColor(if (Skin.dark) 0xFF404040.toInt() else 0xFFE0E0E0.toInt())
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        if (item.kind == Kind.CHANNEL) {
            val size = if (old) 70 else 70
            val avatar = Ui.avatar(ctx, item.thumb, size)
            val box = FrameLayout(ctx)
            box.addView(avatar, FrameLayout.LayoutParams(ctx.dp(size), ctx.dp(size), Gravity.CENTER))
            row.addView(box, LinearLayout.LayoutParams(ctx.dp(if (large) 160 else 124), ctx.dp(size)))
        } else {
            thumbBox.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
            Images.load(img, item.thumb, 400)
            badgeFor(ctx, item, large)?.let { thumbBox.addView(it) }
            row.addView(thumbBox, LinearLayout.LayoutParams(ctx.dp(tw), ctx.dp(th)))
        }

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (old) Gravity.CENTER_VERTICAL else Gravity.TOP
            setPadding(ctx.dp(12), 0, ctx.dp(2), 0)
        }
        col.addView(Ui.text(ctx, item.title, 14f, Skin.text, !old, 2).apply { setLineSpacing(0f, 1.05f) })
        val by = byline(item)
        if (by.isNotEmpty()) col.addView(Ui.text(ctx, by, 12f, Skin.subtext, false, 2).apply { setPadding(0, ctx.dp(3), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, ctx.dp(th), 1f))
        if (showMenu) row.addView(menuButton(ctx, nav, item), LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)))

        row.background = Ui.ripple(null)
        row.setOnClickListener { if (onClick != null) onClick() else nav.openItem(item) }
        return if (old) Ui.withBottomBorder(ctx, row) else row
    }
}
