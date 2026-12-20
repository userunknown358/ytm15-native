package com.ytm15.app

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

class AboutScreen : Screen() {
    override val title = "About"

    override fun createView(): View {
        val feed = Feed(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.dp(20), ctx.dp(24), ctx.dp(20), ctx.dp(24))
        }
        col.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.youtube_mobile_2015_logo_with_shadow)
            layoutParams = LinearLayout.LayoutParams(ctx.dp(120), ctx.dp(120))
        })
        col.addView(Ui.text(ctx, "YouTube Mobile 2015 / YTm15", 20f, Skin.text, true).apply { gravity = Gravity.CENTER; setPadding(0, ctx.dp(12), 0, ctx.dp(4)) })
        col.addView(Ui.text(ctx, "Native Android edition", 14f, Skin.subtext).apply { gravity = Gravity.CENTER })
        val body = """
            A native Android client based on the 2015 YouTube app for Android. This edition is written entirely in Kotlin with native views, with no WebView and no HTML.

            \u2022 2015 Material look, plus the dematerialized 2013 look (Settings \u203A Dematerialized UI)
            \u2022 Light and dark themes
            \u2022 Native ExoPlayer with quality and speed selection
            \u2022 Search with filters, channels, playlists, comments
            \u2022 Local library, history and subscriptions

            Data comes from Invidious and yt-api; both can be changed in Settings.
        """.trimIndent().replace("\\u2022", "\u2022").replace("\\u203A", "\u203A")
        col.addView(Ui.text(ctx, body, 14f, Skin.text).apply { setPadding(0, ctx.dp(20), 0, 0); setLineSpacing(0f, 1.25f) })
        col.addView(Ui.text(ctx, "Issues / feedback: github.com/ytm15/ytm15.github.io", 13f, Skin.link).apply { setPadding(0, ctx.dp(20), 0, 0) })
        feed.col.addView(col)
        return feed.scroll
    }
}
