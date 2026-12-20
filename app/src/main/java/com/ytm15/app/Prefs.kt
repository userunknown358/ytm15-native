package com.ytm15.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Native replacement for the web app's localStorage + "expflags".
 * Key names intentionally match the original flag names.
 */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("ytm15", Context.MODE_PRIVATE)
    }

    fun bool(key: String, def: Boolean): Boolean = sp.getBoolean(key, def)
    fun setBool(key: String, v: Boolean) { sp.edit().putBoolean(key, v).apply() }
    fun int(key: String, def: Int): Int = sp.getInt(key, def)
    fun setInt(key: String, v: Int) { sp.edit().putInt(key, v).apply() }
    val useLocalInstance get() = bool("APP_USE_LOCAL_INSTANCE", true)
    fun str(key: String, def: String): String = sp.getString(key, def) ?: def
    fun setStr(key: String, v: String) { sp.edit().putString(key, v).apply() }

    // ---- appearance -------------------------------------------------------
    val dark get() = bool("DARK_THEME", false)
    val dematerialize get() = bool("APP_DEMATERIALIZE_UI", false)
    val headerRed get() = bool("HEADER_RED_STYLE", true)
    val headerShorter get() = bool("HEADER_SHORTER_SIZE", false)
    val bottomPivot get() = bool("WEB_ENABLE_PIVOT_BAR", false)
    val disableTabIcons get() = bool("DISABLE_TAB_ICONS", false)
    val largeCompactThumbs get() = bool("COMPACT_ITEM_LARGER_THUMBNAILS", false)
    val subscribeUppercase get() = bool("SUBSCRIBE_BTN_UPPERCASE", false)
    val lighterBorders get() = bool("LIGHTER_BORDER_COLORS", false)
    val noAnimations get() = bool("APP_NO_ANDROID_ANIMATIONS", false)
    val headerBranding get() = str("HEADER_YOUTUBE_BRANDING", "YouTube") // YouTube | Red | Premium
    val darkShade get() = str("DARK_THEME_HASH_COLOR", "#30") // #30 #28 #25 #21
    val autoplayNext get() = bool("WATCH_AUTOPLAY_SWITCH", true)
    val formatCounts get() = bool("WATCH_FORMAT_LIKE_COUNTS", false)
    val watchNoLines get() = bool("WATCH_UI_NO_LINES", false)
    val showDownloadButton get() = bool("WATCH_DOWNLOAD_BUTTON", true)
    val showSaveButton get() = bool("WATCH_SAVE_BUTTON", true)

    // ---- backends ---------------------------------------------------------
    var invidiousUrl: String
        get() {
            var u = str("APP_CUSTOM_INVIDIOUS_URL", Config.DEFAULT_INVIDIOUS).trim()
            if (u.isEmpty()) u = Config.DEFAULT_INVIDIOUS
            if (!u.endsWith("/")) u += "/"
            return u
        }
        set(v) = setStr("APP_CUSTOM_INVIDIOUS_URL", v)
    var rapidApiKey: String
        get() = str("APP_RAPIDAPI_KEY", Config.DEFAULT_RAPIDAPI_KEY)
        set(v) = setStr("APP_RAPIDAPI_KEY", v)

    // ---- local library (replaces WEB_LIBRARY / subscriptions in localStorage)
    private fun readArr(key: String): JSONArray =
        try { JSONArray(str(key, "[]")) } catch (e: Exception) { JSONArray() }

    fun library(): List<Item> = readArr("WEB_LIBRARY").toItems()
    fun history(): List<Item> = readArr("WEB_HISTORY").toItems()

    fun saveToLibrary(item: Item): Boolean {
        val list = library().filter { it.id != item.id }.toMutableList()
        val existed = list.size != library().size
        if (existed) {
            setStr("WEB_LIBRARY", list.toJsonArray().toString())
            return false
        }
        list.add(0, item)
        setStr("WEB_LIBRARY", list.toJsonArray().toString())
        return true
    }
    fun isSaved(id: String) = library().any { it.id == id }

    fun addHistory(item: Item) {
        val list = history().filter { it.id != item.id }.toMutableList()
        list.add(0, item)
        while (list.size > 100) list.removeAt(list.size - 1)
        setStr("WEB_HISTORY", list.toJsonArray().toString())
    }
    fun clearHistory() = setStr("WEB_HISTORY", "[]")

    fun subscriptions(): List<Item> = readArr("WEB_SUBSCRIPTIONS").toItems()
    fun isSubscribed(channelId: String) = subscriptions().any { it.id == channelId }
    /** returns true when now subscribed */
    fun toggleSubscription(ch: Item): Boolean {
        val list = subscriptions().toMutableList()
        val idx = list.indexOfFirst { it.id == ch.id }
        val nowSubscribed: Boolean
        if (idx >= 0) { list.removeAt(idx); nowSubscribed = false } else { list.add(0, ch); nowSubscribed = true }
        setStr("WEB_SUBSCRIPTIONS", list.toJsonArray().toString())
        return nowSubscribed
    }

    private fun JSONArray.toItems(): List<Item> {
        val out = ArrayList<Item>()
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(Item.fromJson(o))
        }
        return out
    }
    private fun List<Item>.toJsonArray(): JSONArray {
        val a = JSONArray()
        for (it in this) a.put(it.toJson())
        return a
    }
}
