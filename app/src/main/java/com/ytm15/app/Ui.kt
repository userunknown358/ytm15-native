package com.ytm15.app

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h)

/** FrameLayout that keeps a fixed aspect ratio (16:9 thumbnails). */
class AspectFrame(ctx: Context, private val ratio: Float = 16f / 9f) : FrameLayout(ctx) {
    var fullscreenMode = false
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (fullscreenMode) { super.onMeasure(widthMeasureSpec, heightMeasureSpec); return }
        val w = MeasureSpec.getSize(widthMeasureSpec)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((w / ratio).toInt(), MeasureSpec.EXACTLY)
        )
    }
}

object Ui {
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)

    fun text(
        ctx: Context, s: CharSequence, sp: Float, color: Int,
        bold: Boolean = false, lines: Int = 0
    ): TextView = TextView(ctx).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = if (bold) medium else Typeface.DEFAULT
        if (lines > 0) { maxLines = lines; ellipsize = TextUtils.TruncateAt.END }
        includeFontPadding = false
    }

    fun rect(color: Int, radius: Float = 0f, stroke: Int = 0, strokeW: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (strokeW > 0) setStroke(strokeW, stroke)
        }

    fun ripple(content: Drawable?, rippleColor: Int = if (Skin.dark) 0x33FFFFFF else 0x22000000): Drawable =
        RippleDrawable(ColorStateList.valueOf(rippleColor), content, if (content == null) ColorDrawable(Color.WHITE) else null)

    fun icon(ctx: Context, res: Int, sizeDp: Int, tint: Int? = null): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
        if (tint != null) setColorFilter(tint)
    }

    /** 48dp tappable icon with ripple. */
    fun iconButton(ctx: Context, res: Int, tint: Int?, desc: String, onClick: () -> Unit): ImageView =
        ImageView(ctx).apply {
            setImageResource(res)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(ctx.dp(12), ctx.dp(12), ctx.dp(12), ctx.dp(12))
            layoutParams = LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48))
            if (tint != null) setColorFilter(tint)
            background = ripple(null, 0x33FFFFFF)
            contentDescription = desc
            setOnClickListener { onClick() }
        }

    fun circleClip(v: View) {
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) { outline.setOval(0, 0, view.width, view.height) }
        }
        v.clipToOutline = true
    }

    /** Round avatars in 2015, square in the dematerialized/2013 skin (see .style-2013 .profile-img). */
    fun avatar(ctx: Context, url: String?, sizeDp: Int): ImageView = ImageView(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
        scaleType = ImageView.ScaleType.CENTER_CROP
        setBackgroundColor(if (Skin.dark) 0xFF404040.toInt() else 0xFFDDDDDD.toInt())
        if (!Skin.old) circleClip(this)
        Images.load(this, url, 160, R.drawable.ic_default_channel_placeholder_bg)
    }

    fun spinner(ctx: Context): View {
        val box = FrameLayout(ctx)
        val pb = ProgressBar(ctx)
        pb.indeterminateTintList = ColorStateList.valueOf(Skin.accent)
        box.addView(pb, FrameLayout.LayoutParams(ctx.dp(44), ctx.dp(44), Gravity.CENTER))
        box.minimumHeight = ctx.dp(120)
        return box
    }

    fun message(ctx: Context, s: String): View = FrameLayout(ctx).apply {
        setPadding(ctx.dp(24), ctx.dp(32), ctx.dp(24), ctx.dp(32))
        addView(text(ctx, s, 16f, Skin.subtext).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, WRAP))
    }

    fun errorBox(ctx: Context, msg: String, retry: () -> Unit): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.dp(24), ctx.dp(40), ctx.dp(24), ctx.dp(24))
        }
        col.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.alert_error)
            layoutParams = LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48))
        })
        col.addView(text(ctx, msg, 16f, Skin.subtext).apply {
            gravity = Gravity.CENTER
            setPadding(0, ctx.dp(12), 0, ctx.dp(16))
        })
        col.addView(button(ctx, "Retry", ButtonStyle.GREY) { retry() })
        return col
    }

    enum class ButtonStyle { BRAND, GREY, FLAT }

    fun button(ctx: Context, label: String, style: ButtonStyle, onClick: () -> Unit): TextView {
        val old = Skin.old
        val t = text(
            ctx, if (Prefs.subscribeUppercase || style != ButtonStyle.FLAT) label.uppercase() else label,
            14f, when (style) {
                ButtonStyle.BRAND -> if (old || !Skin.dark) Color.WHITE else 0xFFFF4E45.toInt()
                ButtonStyle.GREY -> if (Skin.dark) 0xFFF1F1F1.toInt() else 0xFF444444.toInt()
                ButtonStyle.FLAT -> Skin.text
            }, true
        )
        t.gravity = Gravity.CENTER
        t.setPadding(ctx.dp(16), ctx.dp(10), ctx.dp(16), ctx.dp(10))
        val base: Drawable = when (style) {
            ButtonStyle.BRAND ->
                if (old) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFE62117.toInt(), 0xFFD62117.toInt())).apply {
                    cornerRadius = ctx.dpf(2f); setStroke(ctx.dp(1), 0xFFD10000.toInt())
                } else rect(if (Skin.dark) 0x00000000 else Skin.subscribeBg, ctx.dpf(2f))
            ButtonStyle.GREY -> rect(Skin.buttonGreyBg, ctx.dpf(2f))
            ButtonStyle.FLAT -> rect(0x00000000)
        }
        t.background = ripple(base)
        t.setOnClickListener { onClick() }
        return t
    }

    fun divider(ctx: Context, insetDp: Int = 0): View = View(ctx).apply {
        setBackgroundColor(Skin.divider)
        layoutParams = LinearLayout.LayoutParams(MATCH, maxOf(1, ctx.dp(1))).apply { setMargins(ctx.dp(insetDp), 0, ctx.dp(insetDp), 0) }
    }

    fun shelfHeader(ctx: Context, title: String, subtitle: String? = null): View {
        val old = Skin.old
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(if (old) 16 else 15), ctx.dp(16), ctx.dp(15), ctx.dp(if (old) 12 else 8))
        }
        col.addView(text(ctx, title, 18f, Skin.text, !old).apply { if (old) typeface = light })
        if (subtitle != null) col.addView(text(ctx, subtitle, 14f, Skin.subtext))
        if (!old) return col
        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(col)
        wrap.addView(divider(ctx, 6))
        return wrap
    }

    fun dialogBuilder(ctx: Context): AlertDialog.Builder = AlertDialog.Builder(
        ctx, if (Skin.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert
    )

    fun listDialog(ctx: Context, title: String?, options: List<String>, selected: Int = -1, onPick: (Int) -> Unit) {
        val b = dialogBuilder(ctx)
        if (title != null) b.setTitle(title)
        if (selected >= 0) b.setSingleChoiceItems(options.toTypedArray(), selected) { d, i -> d.dismiss(); onPick(i) }
        else b.setItems(options.toTypedArray()) { _, i -> onPick(i) }
        b.show()
    }

    fun contentCard(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        if (Skin.old) {
            background = rect(Skin.cardBg, ctx.dpf(2f), Skin.cardBorder, ctx.dp(1))
            elevation = ctx.dpf(1.5f)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.dp(10), ctx.dp(10), ctx.dp(10), 0) }
        } else {
            setBackgroundColor(Skin.pageBg)
        }
    }

    fun withBottomBorder(ctx: Context, v: View): View {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(v)
        col.addView(divider(ctx, 6))
        return col
    }

    @Suppress("unused")
    fun layered(vararg d: Drawable): Drawable = LayerDrawable(d)
}
