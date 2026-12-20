package com.ytm15.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL

/** Minimal async image loader (memory cache + background decode) so no extra library is needed. */
object Images {
    private lateinit var cache: LruCache<String, Bitmap>

    fun init(@Suppress("UNUSED_PARAMETER") ctx: Context) {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
        cache = object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }

    fun load(view: ImageView, url: String?, targetWidth: Int = 480, placeholder: Int = 0) {
        view.tag = url
        if (url.isNullOrEmpty()) {
            if (placeholder != 0) view.setImageResource(placeholder) else view.setImageDrawable(null)
            return
        }
        val cached = cache.get(url)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        if (placeholder != 0) view.setImageResource(placeholder) else view.setImageDrawable(null)
        Bg.run({ fetch(url, targetWidth) }, { bmp ->
            if (bmp != null) {
                cache.put(url, bmp)
                if (view.tag == url) {
                    view.setImageBitmap(bmp)
                    if (!Prefs.noAnimations) {
                        view.alpha = 0f
                        view.animate().alpha(1f).setDuration(180).start()
                    }
                }
            }
        })
    }

    private fun fetch(url: String, targetWidth: Int): Bitmap? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 12000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", Config.USER_AGENT)
            val bytes = c.inputStream.use { it.readBytes() }
            c.disconnect()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (e: Exception) {
            null
        }
    }
}
