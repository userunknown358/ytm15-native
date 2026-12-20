package com.ytm15.app

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity(), Nav {
    override val context get() = this

    private val stack = ArrayList<Screen>()
    private lateinit var rootCol: LinearLayout
    private lateinit var headerHost: FrameLayout
    private lateinit var topTabHost: FrameLayout
    private lateinit var content: FrameLayout
    private lateinit var bottomTabHost: FrameLayout
    private lateinit var overlayHost: FrameLayout

    private var searchMode = false
    private var searchInput: EditText? = null
    private var suggestionBox: LinearLayout? = null
    private var suggestSeq = 0
    private var fullscreen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val frame = FrameLayout(this)
        rootCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headerHost = FrameLayout(this)
        topTabHost = FrameLayout(this)
        content = FrameLayout(this)
        bottomTabHost = FrameLayout(this)
        rootCol.addView(headerHost, LinearLayout.LayoutParams(MATCH, WRAP))
        rootCol.addView(topTabHost, LinearLayout.LayoutParams(MATCH, WRAP))
        rootCol.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        rootCol.addView(bottomTabHost, LinearLayout.LayoutParams(MATCH, WRAP))
        frame.addView(rootCol, FrameLayout.LayoutParams(MATCH, MATCH))
        overlayHost = FrameLayout(this)
        frame.addView(overlayHost, FrameLayout.LayoutParams(MATCH, MATCH))
        overlayHost.visibility = View.GONE
        setContentView(frame)

        applyWindowSkin()
        val first = handleLinkIntent(intent) ?: HomeScreen()
        first.nav = this
        stack.add(first)
        show(first)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val s = handleLinkIntent(intent) ?: return
        push(s)
    }

    private fun handleLinkIntent(i: Intent?): Screen? {
        val data: Uri = i?.data ?: return null
        val id = when {
            data.host == "youtu.be" -> data.lastPathSegment
            else -> data.getQueryParameter("v")
        } ?: return null
        return WatchScreen(Item(Kind.VIDEO, id, "", "", "", Api.videoThumb(id))).also { it.nav = this }
    }

    // ---- skin ---------------------------------------------------------------
    private fun applyWindowSkin() {
        window.statusBarColor = Skin.statusBar
        window.navigationBarColor = if (Skin.dark || Skin.old) Color.BLACK else 0xFFF1F1F1.toInt()
        rootCol.setBackgroundColor(Skin.pageBg)
        if (Build.VERSION.SDK_INT >= 23) {
            var f = window.decorView.systemUiVisibility
            f = if (Skin.statusBarLight) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            window.decorView.systemUiVisibility = f
        }
    }

    override fun refreshSkin() {
        applyWindowSkin()
        for (s in stack) { s.view = null }
        show(stack.last())
    }

    override fun requestHeaderRefresh() { buildHeader(stack.last()); buildTabs(stack.last()) }

    // ---- navigation -----------------------------------------------------------
    override fun push(s: Screen) {
        s.nav = this
        if (searchMode) exitSearchMode()
        if (stack.isNotEmpty()) stack.last().onPause()
        stack.add(s)
        show(s)
    }

    private fun show(s: Screen) {
        content.removeAllViews()
        if (s.view == null) s.view = s.createView()
        content.addView(s.view, FrameLayout.LayoutParams(MATCH, MATCH))
        buildHeader(s)
        buildTabs(s)
        s.onResume()
    }

    override fun back() {
        if (searchMode) { exitSearchMode(); return }
        if (fullscreen) { if (!stack.last().onBackPressed()) setFullscreen(false); return }
        val top = stack.last()
        if (top.onBackPressed()) return
        if (stack.size > 1) {
            stack.removeAt(stack.size - 1)
            top.destroy()
            show(stack.last())
        } else finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { back() }

    override fun onResume() {
        super.onResume()
        // re-check the on-device instance every 10 minutes while the app is in use
        if (Prefs.useLocalInstance && System.currentTimeMillis() - LocalInstance.lastCheck > 10 * 60 * 1000) {
            Bg.io { LocalInstance.probe() }
        }
    }

    override fun onPause() { super.onPause(); stack.lastOrNull()?.onPause() }
    override fun onDestroy() { for (s in stack) s.destroy(); super.onDestroy() }

    override fun openItem(item: Item) {
        when (item.kind) {
            Kind.VIDEO -> push(WatchScreen(item))
            Kind.CHANNEL -> push(ChannelScreen(item.id, item.title))
            Kind.PLAYLIST -> push(PlaylistScreen(item.id, item.title))
        }
    }

    override fun openSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        if (searchMode) exitSearchMode()
        if (stack.last() is SearchScreen) {
            val old = stack.removeAt(stack.size - 1)
            old.destroy()
        }
        push(SearchScreen(q))
    }

    override fun toast(msg: String) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }

    override fun share(text: String) {
        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        startActivity(Intent.createChooser(i, "Share"))
    }

    override fun setFullscreen(on: Boolean) {
        fullscreen = on
        headerHost.visibility = if (on) View.GONE else View.VISIBLE
        topTabHost.visibility = if (on) View.GONE else View.VISIBLE
        bottomTabHost.visibility = if (on) View.GONE else View.VISIBLE
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        var f = window.decorView.systemUiVisibility
        val flags = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        f = if (on) f or flags else f and flags.inv()
        window.decorView.systemUiVisibility = f
    }

    // ---- header ---------------------------------------------------------------
    private fun headerHeightDp(): Int = if (Prefs.headerShorter) (if (Skin.old) 46 else 48) else 56

    private fun buildHeader(s: Screen) {
        headerHost.removeAllViews()
        if (s.headerMode == HeaderMode.NONE) { headerHost.visibility = View.GONE; return }
        headerHost.visibility = if (fullscreen) View.GONE else View.VISIBLE

        val old = Skin.old
        val fg = Skin.headerFg
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
            background = if (old) {
                GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Skin.headerGradTop, Skin.headerGradBottom))
            } else GradientDrawable().apply { setColor(Skin.headerSolid) }
            elevation = dpf(if (old) 2f else 4f)
        }
        // 2013 skin uses the Holo caret + action-bar logo; 2015 uses the Material arrow
        if (s.showBack) {
            bar.addView(Ui.iconButton(this, if (old) R.drawable.abc_ic_ab_back_holo_light else R.drawable.v_back,
                if (old && !Skin.dark) null else fg, "Go back") { back() })
        } else bar.addView(View(this), LinearLayout.LayoutParams(dp(12), 1))

        if (old) {
            bar.addView(ImageView(this).apply {
                setImageResource(R.drawable.action_bar_logo_release)
                layoutParams = LinearLayout.LayoutParams(dp(37), dp(32)).apply { rightMargin = dp(8) }
            })
        }

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (s.headerMode == HeaderMode.HOME && !old && !Skin.headerIsRed) {
            titleCol.addView(ImageView(this).apply {
                val b = Prefs.headerBranding
                val res = when {
                    b == "Red" && Skin.dark -> R.drawable.yt_red_wordmark_header_dark
                    b == "Red" -> R.drawable.yt_red_wordmark_header_light
                    b == "Premium" && Skin.dark -> R.drawable.yt_premium_wordmark_header_dark
                    b == "Premium" -> R.drawable.yt_premium_wordmark_header_light
                    Skin.dark -> R.drawable.yt_wordmark_header_dark
                    else -> R.drawable.yt_wordmark_header_light
                }
                setImageResource(res)
                adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(dp(90), dp(20)).apply { leftMargin = dp(4) }
            })
        } else {
            val label = when {
                s.headerMode == HeaderMode.HOME -> if (old) "" else when (Prefs.headerBranding) {
                    "Red" -> "YouTube Red"; "Premium" -> "YouTube Premium"; else -> "YouTube" }
                else -> s.title
            }
            if (label.isNotEmpty()) titleCol.addView(Ui.text(this, label, if (old) 17.5f else 19f, fg, false, 1).apply {
                if (old) typeface = Ui.light
                if (s.headerMode == HeaderMode.SEARCH_RESULTS) { setOnClickListener { enterSearchMode(s.title) } }
            })
        }
        bar.addView(titleCol, LinearLayout.LayoutParams(0, dp(headerHeightDp()), 1f))

        if (s.headerMode == HeaderMode.HOME) {
            bar.addView(Ui.iconButton(this, R.drawable.v_cast, fg, "Open link") { promptLink() })
        }
        bar.addView(Ui.iconButton(this, if (old) R.drawable.ic_menu_search else R.drawable.v_search,
            if (old && !Skin.dark) null else fg, "Search") {
            enterSearchMode(if (s.headerMode == HeaderMode.SEARCH_RESULTS) s.title else "")
        })
        bar.addView(Ui.iconButton(this, if (old) R.drawable.abc_ic_menu_moreoverflow_normal_holo_light else R.drawable.v_more,
            if (old && !Skin.dark) null else fg, "More") { showOverflow() })
        headerHost.addView(bar, FrameLayout.LayoutParams(MATCH, dp(headerHeightDp())))
    }

    private fun showOverflow() {
        val opts = listOf("Library", "Settings", "About")
        Ui.listDialog(this, null, opts) {
            when (it) {
                0 -> if (stack.last() !is HomeScreen) push(HomeScreen(3)) else (stack.last() as HomeScreen).selectTab(3)
                1 -> push(SettingsScreen())
                2 -> push(AboutScreen())
            }
        }
    }

    private fun promptLink() {
        val input = EditText(this).apply {
            hint = "https://youtu.be/..."
            setSingleLine(true)
            setTextColor(Skin.text)
            setHintTextColor(Skin.subtext)
        }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input) }
        Ui.dialogBuilder(this).setTitle("Open YouTube link").setView(box)
            .setPositiveButton("Open") { _, _ ->
                val id = extractVideoId(input.text.toString())
                if (id != null) push(WatchScreen(Item(Kind.VIDEO, id, "", "", "", Api.videoThumb(id)))) else toast("That doesn't look like a YouTube link")
            }.setNegativeButton("Cancel", null).show()
    }

    private fun extractVideoId(s: String): String? {
        val t = s.trim()
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(t)) return t
        return Regex("(?:v=|youtu\\.be/|embed/|shorts/|live/)([A-Za-z0-9_-]{11})").find(t)?.groupValues?.get(1)
    }

    // ---- search mode ------------------------------------------------------------
    private fun buildSearchHeader(): View {
        val old = Skin.old
        val fg = if (Skin.dark) 0xFFF1F1F1.toInt() else 0xFF606060.toInt()
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
            background = if (old) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Skin.headerGradTop, Skin.headerGradBottom))
            else GradientDrawable().apply { setColor(if (Skin.dark) 0xFF212121.toInt() else 0xFFF1F1F1.toInt()) }
            elevation = dpf(4f)
        }
        bar.addView(Ui.iconButton(this, R.drawable.v_back, fg, "Back") { exitSearchMode() })
        val input = EditText(this).apply {
            hint = "Search YouTube"
            setHintTextColor(Skin.subtext)
            setTextColor(if (Skin.dark) Color.WHITE else Color.BLACK)
            textSize = 18f
            background = null
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { v, actionId, ev ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH || (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    openSearch(v.text.toString()); true
                } else false
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { loadSuggestions(s?.toString() ?: "") }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchInput = input
        bar.addView(input, LinearLayout.LayoutParams(0, dp(headerHeightDp()), 1f))
        bar.addView(Ui.iconButton(this, R.drawable.v_close, fg, "Clear") { input.setText("") })
        return bar
    }

    private fun enterSearchMode(prefill: String) {
        if (searchMode) return
        searchMode = true
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(buildSearchHeader(), LinearLayout.LayoutParams(MATCH, dp(headerHeightDp())))
        val sb = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        scroll.addView(sb)
        suggestionBox = sb
        col.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        overlayHost.removeAllViews()
        overlayHost.setBackgroundColor(Skin.pageBg)
        overlayHost.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        overlayHost.visibility = View.VISIBLE
        searchInput?.apply {
            setText(prefill)
            setSelection(prefill.length)
            requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(this, 0)
        }
    }

    private fun exitSearchMode() {
        searchMode = false
        suggestSeq++
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(window.decorView.windowToken, 0)
        overlayHost.removeAllViews()
        overlayHost.visibility = View.GONE
        searchInput = null
        suggestionBox = null
        buildHeader(stack.last())
    }

    private fun loadSuggestions(q: String) {
        val box = suggestionBox ?: return
        val seq = ++suggestSeq
        if (q.isBlank()) { box.removeAllViews(); return }
        Bg.run({ Api.suggestions(q) }, { list ->
            if (seq != suggestSeq || !searchMode) return@run
            box.removeAllViews()
            for (sug in list.take(10)) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), 0, dp(4), 0)
                    background = Ui.ripple(null)
                    setOnClickListener { openSearch(sug) }
                }
                row.addView(Ui.text(this, sug, 16f, Skin.text, false, 1), LinearLayout.LayoutParams(0, dp(48), 1f).apply { })
                (row.getChildAt(0) as TextView).gravity = Gravity.CENTER_VERTICAL
                row.addView(Ui.iconButton(this, R.drawable.v_back, Skin.subtext, "Use suggestion") {
                    searchInput?.apply { setText(sug); setSelection(sug.length) }
                }.apply { rotation = 45f })
                box.addView(row, LinearLayout.LayoutParams(MATCH, dp(48)))
            }
        })
    }

    // ---- tab bar (pivot) ------------------------------------------------------
    private fun buildTabs(s: Screen) {
        topTabHost.removeAllViews()
        bottomTabHost.removeAllViews()
        val tabs = s.tabs ?: return
        if (searchMode) return
        val old = Skin.old
        val bottom = Prefs.bottomPivot
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(if (bottom) (if (Skin.dark) 0xFF212121.toInt() else 0xFFF8F8F8.toInt()) else Skin.tabBarBg)
            if (!bottom && !old) elevation = dpf(4f)
        }
        tabs.forEachIndexed { i, t ->
            val sel = i == s.selectedTab
            val cell = FrameLayout(this)
            val color = when {
                bottom -> if (sel) Skin.accent else Skin.subtext
                sel -> Skin.tabSelFg
                else -> Skin.tabFg
            }
            if (Prefs.disableTabIcons) {
                cell.addView(
                    Ui.text(this, if (old) t.label else t.label.uppercase(), if (old) 16f else 14f, color, true).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER)
                )
            } else {
                // icon with its text label underneath
                val stack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
                stack.addView(ImageView(this).apply {
                    setImageResource(t.icon); setColorFilter(color)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(dp(26), dp(26)))
                stack.addView(Ui.text(this, t.label, 11f, color, sel, 1).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(2), 0, 0)
                })
                cell.addView(stack, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
            }
            // selected indicator
            val ind = View(this).apply {
                setBackgroundColor(if (sel) (if (bottom) Skin.accent else Skin.tabIndicator) else Color.TRANSPARENT)
            }
            cell.addView(ind, FrameLayout.LayoutParams(MATCH, dp(3), if (bottom) Gravity.TOP else Gravity.BOTTOM))
            cell.background = Ui.ripple(null, 0x22FFFFFF)
            cell.contentDescription = t.label
            cell.setOnClickListener { s.onTab(i); buildTabs(s) }
            bar.addView(cell, LinearLayout.LayoutParams(0, dp(if (Prefs.headerShorter) 52 else 58), 1f))
            if (old && i < tabs.size - 1) {
                bar.addView(View(this).apply { setBackgroundColor(0xFFDDDDDD.toInt()) }, LinearLayout.LayoutParams(dp(1), dp(30)))
            }
        }
        if (bottom) bottomTabHost.addView(bar) else topTabHost.addView(bar)
    }

    // ---- small helpers ----------------------------------------------------------
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density
}
