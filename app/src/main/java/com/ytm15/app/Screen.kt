package com.ytm15.app

import android.content.Context
import android.view.View

data class TabSpec(val icon: Int, val label: String)

/** What the shared header should show for a screen. */
enum class HeaderMode { HOME, TITLE, SEARCH_RESULTS, NONE }

interface Nav {
    val context: Context
    fun push(s: Screen)
    fun back()
    fun openItem(item: Item)
    fun openSearch(query: String)
    fun toast(msg: String)
    fun share(text: String)
    fun refreshSkin()
    fun setFullscreen(on: Boolean)
    fun requestHeaderRefresh()
}

abstract class Screen {
    lateinit var nav: Nav
    var view: View? = null
    var alive = true
        private set

    open val title: String = ""
    open val headerMode: HeaderMode = HeaderMode.TITLE
    open val tabs: List<TabSpec>? = null
    open var selectedTab = 0
    open val showBack: Boolean get() = true

    protected val ctx: Context get() = nav.context

    abstract fun createView(): View

    open fun onTab(index: Int) {}
    open fun onPause() {}
    open fun onResume() {}
    /** return true when the screen consumed the back press */
    open fun onBackPressed(): Boolean = false

    fun destroy() {
        alive = false
        onDestroy()
    }
    open fun onDestroy() {}

    /** Run background work and deliver the result only while the screen is still alive. */
    fun <T> task(work: () -> T, ok: (T) -> Unit, fail: (Exception) -> Unit = {}) {
        Bg.run(work, { if (alive) ok(it) }, { if (alive) fail(it) })
    }
}
