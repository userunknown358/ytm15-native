package com.ytm15.app

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch

/** Native settings + the ExpFlags that apply to this client (settings.js). */
class SettingsScreen : Screen() {
    override val title = "Settings"

    private class BoolFlag(val key: String, val label: String, val def: Boolean, val skin: Boolean = false)

    private val flags = listOf(
        BoolFlag("DARK_THEME", "Dark theme", false, true),
        BoolFlag("APP_DEMATERIALIZE_UI", "Dematerialized UI (2013 look)", false, true),
        BoolFlag("HEADER_RED_STYLE", "Red header", true, true),
        BoolFlag("HEADER_SHORTER_SIZE", "Shorter header", false, true),
        BoolFlag("WEB_ENABLE_PIVOT_BAR", "Pivot bar at the bottom", false, true),
        BoolFlag("DISABLE_TAB_ICONS", "Text tabs instead of icons", false, true),
        BoolFlag("COMPACT_ITEM_LARGER_THUMBNAILS", "Larger thumbnails in lists", false, true),
        BoolFlag("LIGHTER_BORDER_COLORS", "Lighter border colours", false, true),
        BoolFlag("SUBSCRIBE_BTN_UPPERCASE", "Uppercase subscribe button", false, true),
        BoolFlag("WATCH_AUTOPLAY_SWITCH", "Autoplay next video", true),
        BoolFlag("WATCH_FORMAT_LIKE_COUNTS", "Compact like / view counts", false),
        BoolFlag("WATCH_DOWNLOAD_BUTTON", "Show download button", true),
        BoolFlag("WATCH_SAVE_BUTTON", "Show save button", true),
        BoolFlag("APP_NO_ANDROID_ANIMATIONS", "Disable animations", false)
    )

    override fun createView(): View {
        val feed = Feed(ctx)
        feed.col.addView(Ui.shelfHeader(ctx, "General"))
        feed.col.addView(textRow("Saved data", "Clear watch history") { Prefs.clearHistory(); nav.toast("History cleared") })

        feed.col.addView(Ui.shelfHeader(ctx, "Appearance & ExpFlags"))
        for (f in flags) feed.col.addView(switchRow(f))
        feed.col.addView(optionRow("DARK_THEME_HASH_COLOR", "Dark theme shade", listOf("#30", "#28", "#25", "#21")))
        feed.col.addView(optionRow("HEADER_YOUTUBE_BRANDING", "Header branding", listOf("YouTube", "Red", "Premium")))

        feed.col.addView(Ui.shelfHeader(ctx, "On-device instance"))
        feed.col.addView(switchRow(BoolFlag("APP_USE_LOCAL_INSTANCE", "Use the on-device instance (no external Invidious needed)", true)))
        val h = LocalInstance.health
        val statusWord = when (h) {
            LocalInstance.Health.HEALTHY -> "Healthy"
            LocalInstance.Health.BLOCKED -> "Blocked by YouTube"
            else -> "Unknown"
        }
        val last = Prefs.str("LOCAL_LAST_RESET", "never")
        feed.col.addView(textRow("Status: $statusWord", LocalInstance.message + "\nAutomatic resets: ${LocalInstance.resets} (last: $last)") {})
        feed.col.addView(textRow("Check now", "Ask YouTube for a test video; resets automatically if blocked") {
            nav.toast("Checking\u2026")
            task({ LocalInstance.probe() }, { r -> nav.toast("Instance: $r"); nav.refreshSkin() }, { nav.toast("Check failed") })
        })
        feed.col.addView(textRow("Reset instance now", "Clears cookies, visitor identity, caches and client profile") {
            nav.toast("Resetting\u2026")
            task({ LocalInstance.reset("manual reset"); LocalInstance.probe() }, { nav.toast("Instance reset"); nav.refreshSkin() }, { nav.toast("Reset failed") })
        })

        feed.col.addView(Ui.shelfHeader(ctx, "Servers (fallbacks)"))
        feed.col.addView(inputRow("Invidious instance", Prefs.invidiousUrl) { v -> Prefs.invidiousUrl = v })
        feed.col.addView(inputRow("RapidAPI key (yt-api)", mask(Prefs.rapidApiKey)) { v -> if (v.isNotBlank()) Prefs.rapidApiKey = v.trim() })
        return feed.scroll
    }

    private fun mask(s: String) = if (s.length > 8) s.take(4) + "\u2026" + s.takeLast(4) else s

    private fun rowBase(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.dp(16), ctx.dp(12), ctx.dp(16), ctx.dp(12))
        background = Ui.ripple(null)
        minimumHeight = ctx.dp(56)
    }

    private fun labels(title: String, sub: String?): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(Ui.text(ctx, title, 16f, Skin.text))
        if (!sub.isNullOrEmpty()) addView(Ui.text(ctx, sub, 13f, Skin.subtext, false, 2).apply { setPadding(0, ctx.dp(2), 0, 0) })
    }

    private fun switchRow(f: BoolFlag): View {
        val row = rowBase()
        row.addView(labels(f.label, null), LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = Switch(ctx).apply { isChecked = Prefs.bool(f.key, f.def) }
        row.addView(sw)
        sw.setOnCheckedChangeListener { _, on ->
            Prefs.setBool(f.key, on)
            if (f.skin) nav.refreshSkin()
        }
        row.setOnClickListener { sw.toggle() }
        return row
    }

    private fun optionRow(key: String, title: String, options: List<String>): View {
        val row = rowBase()
        val cur = Prefs.str(key, options[0])
        val lab = labels(title, cur)
        row.addView(lab, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.setOnClickListener {
            Ui.listDialog(ctx, title, options, options.indexOf(Prefs.str(key, options[0])).coerceAtLeast(0)) { i ->
                Prefs.setStr(key, options[i]); nav.refreshSkin()
            }
        }
        return row
    }

    private fun textRow(title: String, sub: String, onClick: () -> Unit): View {
        val row = rowBase()
        row.addView(labels(title, sub), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.setOnClickListener { onClick() }
        return row
    }

    private fun inputRow(title: String, value: String, onSave: (String) -> Unit): View {
        val row = rowBase()
        row.addView(labels(title, value), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.setOnClickListener {
            val input = EditText(ctx).apply {
                setSingleLine(true); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setTextColor(Skin.text)
            }
            val box = FrameLayout(ctx).apply { setPadding(ctx.dp(20), ctx.dp(8), ctx.dp(20), 0); addView(input) }
            Ui.dialogBuilder(ctx).setTitle(title).setView(box)
                .setPositiveButton("Save") { _, _ -> onSave(input.text.toString()); nav.refreshSkin() }
                .setNegativeButton("Cancel", null).show()
        }
        return row
    }
}
