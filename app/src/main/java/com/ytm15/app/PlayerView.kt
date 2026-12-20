package com.ytm15.app

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

/** Native 2015-style video player (replaces player.js / player.css) built on ExoPlayer. */
class PlayerView(ctx: Context) : FrameLayout(ctx) {
    var onEnded: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onFullscreen: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var isFullscreen = false
        set(v) { field = v; fsBtn.setImageResource(if (v) R.drawable.ic_vidcontrol_fullscreen_off else R.drawable.ic_vidcontrol_fullscreen_on) }

    private var player: ExoPlayer? = null
    private val surface = SurfaceView(ctx)
    private val poster = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val spinner = ProgressBar(ctx)
    private val errorText = Ui.text(ctx, "", 14f, Color.WHITE).apply { gravity = Gravity.CENTER; visibility = View.GONE }
    private val controls = FrameLayout(ctx)
    private val playBtn = ImageView(ctx)
    private val prevBtn = ImageView(ctx)
    private val nextBtn = ImageView(ctx)
    private val fsBtn = ImageView(ctx)
    private val qualBtn = ImageView(ctx)
    private val seek = SeekBar(ctx)
    private val cur = Ui.text(ctx, "0:00", 12f, Color.WHITE)
    private val dur = Ui.text(ctx, "0:00", 12f, Color.WHITE)
    private val handler = Handler(Looper.getMainLooper())
    private var streams: List<Stream> = emptyList()
    private var streamIndex = 0
    private var dragging = false
    private var speed = 1f
    private val hideRunnable = Runnable { setControlsVisible(false) }
    private val ticker = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && !dragging) {
                val d = p.duration
                if (d > 0) {
                    seek.max = (d / 1000).toInt()
                    seek.progress = (p.currentPosition / 1000).toInt()
                    seek.secondaryProgress = (p.bufferedPosition / 1000).toInt()
                    dur.text = Fmt.duration(d / 1000).ifEmpty { "0:00" }
                }
                cur.text = Fmt.duration(p.currentPosition / 1000).ifEmpty { "0:00" }
            }
            handler.postDelayed(this, 500)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(surface, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(poster, FrameLayout.LayoutParams(MATCH, MATCH))
        spinner.indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        addView(spinner, FrameLayout.LayoutParams(ctx.dp(44), ctx.dp(44), Gravity.CENTER))
        addView(errorText, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER).apply { setMargins(ctx.dp(24), 0, ctx.dp(24), 0) })
        buildControls(ctx)
        addView(controls, FrameLayout.LayoutParams(MATCH, MATCH))

        val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { setControlsVisible(controls.getChildAt(0).visibility != VISIBLE); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val p = player ?: return true
                val delta = if (e.x < width / 2f) -10_000L else 10_000L
                p.seekTo((p.currentPosition + delta).coerceAtLeast(0))
                return true
            }
            override fun onDown(e: MotionEvent): Boolean = true
        })
        controls.setOnTouchListener { _, ev -> gd.onTouchEvent(ev); true }
        handler.post(ticker)
    }

    private fun styleIcon(v: ImageView, res: Int, sizeDp: Int, click: () -> Unit) {
        v.setImageResource(res)
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.setPadding(context.dp(6), context.dp(6), context.dp(6), context.dp(6))
        v.layoutParams = LinearLayout.LayoutParams(context.dp(sizeDp), context.dp(sizeDp))
        v.setOnClickListener { click(); scheduleHide() }
    }

    private fun buildControls(ctx: Context) {
        val dim = View(ctx).apply { setBackgroundColor(0x66000000) }
        controls.addView(dim, FrameLayout.LayoutParams(MATCH, MATCH))

        val center = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        styleIcon(prevBtn, R.drawable.ic_vidcontrol_prev, 56) { onPrev?.invoke() }
        styleIcon(playBtn, R.drawable.ic_vidcontrol_pause, 72) { togglePlay() }
        styleIcon(nextBtn, R.drawable.ic_vidcontrol_next, 56) { onNext?.invoke() }
        center.addView(prevBtn); center.addView(playBtn); center.addView(nextBtn)
        controls.addView(center, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))

        val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dp(8), 0, ctx.dp(4), 0) }
        bottom.addView(cur)
        seek.progressTintList = android.content.res.ColorStateList.valueOf(Skin.brandRed)
        seek.thumbTintList = android.content.res.ColorStateList.valueOf(Skin.brandRed)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) cur.text = Fmt.duration(p.toLong()).ifEmpty { "0:00" } }
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true; handler.removeCallbacks(hideRunnable) }
            override fun onStopTrackingTouch(s: SeekBar?) { dragging = false; player?.seekTo((s?.progress ?: 0) * 1000L); scheduleHide() }
        })
        bottom.addView(seek, LinearLayout.LayoutParams(0, WRAP, 1f))
        bottom.addView(dur)
        styleIcon(qualBtn, R.drawable.ic_vidcontrol_quality, 40) { chooseQuality() }
        styleIcon(fsBtn, R.drawable.ic_vidcontrol_fullscreen_on, 40) { onFullscreen?.invoke() }
        bottom.addView(qualBtn); bottom.addView(fsBtn)
        controls.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        setControlsVisible(true)
    }

    private fun setControlsVisible(v: Boolean) {
        for (i in 0 until controls.childCount) controls.getChildAt(i).visibility = if (v) VISIBLE else GONE
        handler.removeCallbacks(hideRunnable)
        if (v) scheduleHide()
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        if (player?.isPlaying == true) handler.postDelayed(hideRunnable, 3500)
    }

    fun setNavEnabled(prev: Boolean, next: Boolean) {
        prevBtn.alpha = if (prev) 1f else 0.35f; prevBtn.isEnabled = prev
        nextBtn.alpha = if (next) 1f else 0.35f; nextBtn.isEnabled = next
    }

    fun setPoster(url: String) { Images.load(poster, url, 800) }

    fun showError(msg: String) {
        spinner.visibility = GONE
        errorText.text = msg + "\n\nSorry about that..."
        errorText.visibility = VISIBLE
    }

    fun load(list: List<Stream>) {
        streams = list
        streamIndex = pickDefault(list)
        errorText.visibility = GONE
        play(streams[streamIndex], 0)
    }

    private fun pickDefault(list: List<Stream>): Int {
        // prefer the best progressive stream up to 720p, otherwise the last one
        var best = list.size - 1
        for (i in list.indices) {
            val h = Regex("^(\\d+)").find(list[i].label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (h in 1..720) best = i
        }
        return best
    }

    private fun play(s: Stream, startMs: Long) {
        release(keepTicker = true)
        val p = ExoPlayer.Builder(context).build()
        player = p
        p.setVideoSurfaceView(surface)
        if (s.audioUrl.isNotEmpty()) {
            // video-only + audio-only streams are merged on the fly
            val http = DefaultHttpDataSource.Factory().setUserAgent(s.ua.ifEmpty { Config.USER_AGENT })
            val factory = ProgressiveMediaSource.Factory(http)
            val video = factory.createMediaSource(MediaItem.fromUri(s.url))
            val audio = factory.createMediaSource(MediaItem.fromUri(s.audioUrl))
            p.setMediaSource(MergingMediaSource(video, audio))
        } else if (s.ua.isNotEmpty()) {
            val http = DefaultHttpDataSource.Factory().setUserAgent(s.ua)
            p.setMediaSource(ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(s.url)))
        } else {
            p.setMediaItem(MediaItem.fromUri(s.url))
        }
        p.playbackParameters = PlaybackParameters(speed)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                spinner.visibility = if (state == Player.STATE_BUFFERING) VISIBLE else GONE
                if (state == Player.STATE_READY) poster.visibility = GONE
                if (state == Player.STATE_ENDED) { setControlsVisible(true); onEnded?.invoke() }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playBtn.setImageResource(if (isPlaying) R.drawable.ic_vidcontrol_pause else R.drawable.ic_vidcontrol_play)
                if (isPlaying) scheduleHide() else handler.removeCallbacks(hideRunnable)
            }
            override fun onPlayerError(error: PlaybackException) {
                showError("Playback error (${error.errorCodeName})")
                onError?.invoke(error.errorCodeName)
            }
        })
        p.prepare()
        if (startMs > 0) p.seekTo(startMs)
        p.playWhenReady = true
        spinner.visibility = VISIBLE
    }

    private fun chooseQuality() {
        if (streams.isEmpty()) return
        val labels = streams.map { it.label } + listOf("Speed: ${speed}x")
        Ui.listDialog(context, "Quality", labels) { i ->
            if (i == streams.size) {
                val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
                Ui.listDialog(context, "Playback speed", speeds.map { "${it}x" }, speeds.indexOf(speed)) { j ->
                    speed = speeds[j]; player?.playbackParameters = PlaybackParameters(speed)
                }
            } else if (i != streamIndex) {
                val pos = player?.currentPosition ?: 0
                streamIndex = i
                play(streams[i], pos)
            }
        }
    }

    fun togglePlay() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) { p.seekTo(0); p.play(); return }
        if (p.isPlaying) p.pause() else p.play()
    }

    fun pause() { player?.pause() }

    fun release(keepTicker: Boolean = false) {
        player?.release()
        player = null
        if (!keepTicker) { handler.removeCallbacks(ticker); handler.removeCallbacks(hideRunnable) }
    }
}
