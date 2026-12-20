package com.ytm15.app

import android.graphics.Color

/**
 * Colours for every look the original CSS supported:
 *  - 2015 Material (default)           -> html / .dark
 *  - dematerialized 2013 (Holo-ish)    -> html.style-2013 / .style-2013.dark
 * Values are lifted from app/2015YTm.css.
 */
object Skin {
    val dark get() = Prefs.dark
    val old get() = Prefs.dematerialize

    private fun darkBase(): Int = when (Prefs.darkShade) {
        "#28" -> 0xFF282828.toInt()
        "#25" -> 0xFF252525.toInt()
        "#21" -> 0xFF212121.toInt()
        else -> 0xFF303030.toInt()
    }

    val pageBg: Int get() = when {
        old && dark -> 0xFF282828.toInt()
        old -> 0xFFEEEEEE.toInt()
        dark -> darkBase()
        else -> Color.WHITE
    }
    val cardBg: Int get() = if (dark) 0xFF303030.toInt() else Color.WHITE
    val cardBorder: Int get() = if (dark) 0x1A000000 else 0x1A000000
    val text: Int get() = if (dark) 0xFFF1F1F1.toInt() else 0xFF111111.toInt()
    val subtext: Int get() = if (dark) 0xFF909090.toInt() else 0xFF767676.toInt()
    val divider: Int get() = when {
        dark -> 0x33FFFFFF
        Prefs.lighterBorders -> 0x1A000000
        else -> 0x33000000
    }
    val accent: Int get() = if (dark) 0xFF3EA6EF.toInt() else 0xFFE62117.toInt()
    val link: Int get() = if (dark) 0xFF3EA6EF.toInt() else 0xFF167AC6.toInt()
    val brandRed = 0xFFE62117.toInt()

    // ---- header -------------------------------------------------------------
    /** true when the header uses the red 2015 look */
    val headerIsRed: Boolean get() = !old && Prefs.headerRed
    val headerSolid: Int get() = when {
        headerIsRed -> brandRed
        dark -> 0xFF212121.toInt()
        else -> 0xFFF1F1F1.toInt()
    }
    val headerGradTop: Int get() = if (dark) 0xFF3A3A3A.toInt() else 0xFFF4F4F4.toInt()
    val headerGradBottom: Int get() = if (dark) 0xFF2A2A2A.toInt() else 0xFFE1E1E1.toInt()
    val headerFg: Int get() = when {
        old -> if (dark) 0xFFCCCCCC.toInt() else 0xFF747474.toInt()
        headerIsRed -> 0xFFF1F1F1.toInt()
        dark -> 0xFFF1F1F1.toInt()
        else -> 0xFF111111.toInt()
    }
    val statusBar: Int get() = when {
        old -> Color.BLACK
        headerIsRed -> 0xFFBA1B12.toInt()
        dark -> Color.BLACK
        else -> 0xFFCCCCCC.toInt()
    }
    val statusBarLight: Boolean get() = !old && !headerIsRed && !dark

    // ---- tabs ---------------------------------------------------------------
    val tabBarBg: Int get() = when {
        old -> if (dark) 0xFF303030.toInt() else Color.WHITE
        else -> headerSolid
    }
    val tabFg: Int get() = when {
        old -> if (dark) 0x99FFFFFF.toInt() else 0x99000000.toInt()
        headerIsRed -> 0x99FFFFFF.toInt()
        dark -> 0x99FFFFFF.toInt()
        else -> 0x99000000.toInt()
    }
    val tabSelFg: Int get() = when {
        old -> if (dark) 0xFFF1F1F1.toInt() else 0xFF111111.toInt()
        headerIsRed -> 0xFFF1F1F1.toInt()
        dark -> 0xFFF1F1F1.toInt()
        else -> 0xFF111111.toInt()
    }
    val tabIndicator: Int get() = when {
        old -> 0xFFEE0202.toInt()
        headerIsRed -> 0xFFF1F1F1.toInt()
        else -> 0xFFEE0000.toInt()
    }

    // ---- buttons ------------------------------------------------------------
    val subscribeBg: Int get() = brandRed
    val buttonGreyBg: Int get() = if (dark) 0xFF404040.toInt() else 0xFFE8E8E8.toInt()
}
