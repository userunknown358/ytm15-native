package com.ytm15.app

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

/** Scrolling vertical list with loading / error / "near end" helpers (replaces .section-list / .lazy-list). */
class Feed(val ctx: Context) {
    val scroll = ScrollView(ctx)
    val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private var loader: View? = null
    var onNearEnd: (() -> Unit)? = null

    init {
        scroll.setBackgroundColor(Skin.pageBg)
        scroll.isFillViewport = true
        scroll.addView(col, android.view.ViewGroup.LayoutParams(MATCH, WRAP))
        scroll.viewTreeObserver.addOnScrollChangedListener {
            val child = scroll.getChildAt(0) ?: return@addOnScrollChangedListener
            val remaining = child.height - (scroll.scrollY + scroll.height)
            if (remaining < ctx.dp(600)) onNearEnd?.invoke()
        }
    }

    fun add(v: View) { removeLoader(); col.addView(v) }
    fun addKeepLoader(v: View) { col.addView(v) }
    fun clear() { col.removeAllViews(); loader = null }

    fun loading() {
        removeLoader()
        loader = Ui.spinner(ctx).also { col.addView(it) }
    }

    fun removeLoader() {
        loader?.let { col.removeView(it) }
        loader = null
    }

    fun error(msg: String, retry: () -> Unit) {
        removeLoader()
        loader = Ui.errorBox(ctx, friendly(msg), retry).also { col.addView(it) }
    }

    fun empty(msg: String) {
        removeLoader()
        col.addView(Ui.message(ctx, msg))
    }

    companion object {
        fun friendly(msg: String): String =
            if (msg.isBlank() || msg.contains("Unable to resolve", true) || msg.contains("timeout", true) || msg.contains("failed to connect", true))
                "There was an error connecting to the server" else msg
    }
}
