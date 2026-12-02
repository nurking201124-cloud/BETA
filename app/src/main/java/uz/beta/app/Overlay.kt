package uz.beta.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView

/** Boshqa ilovalar ustida aylanuvchi shakl va javob matni */
class Overlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val h = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var tv: TextView? = null
    private var ring: Ring? = null
    private var anim: ValueAnimator? = null
    private val hideRun = Runnable { remove() }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun show(text: String) {
        if (!Settings.canDrawOverlays(ctx)) return
        h.removeCallbacks(hideRun)
        if (root == null) build()
        tv?.text = text
        h.postDelayed(hideRun, 8000L + text.length * 45L)
    }

    private fun build() {
        val r = Ring(ctx)
        val t = TextView(ctx).apply {
            setTextColor(Color.WHITE); textSize = 16f; gravity = Gravity.CENTER
            maxWidth = dp(280); setPadding(dp(8), dp(8), dp(8), 0)
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = GradientDrawable().apply { setColor(0xEE10101C.toInt()); cornerRadius = dp(28).toFloat() }
            addView(r, LinearLayout.LayoutParams(dp(84), dp(84)))
            addView(t, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            setOnClickListener { remove() }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(90) }
        try {
            wm.addView(box, lp)
            root = box; tv = t; ring = r
            anim = ValueAnimator.ofFloat(0f, 360f).apply {
                duration = 2400; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
                addUpdateListener { r.angle = it.animatedValue as Float; r.invalidate() }
                start()
            }
        } catch (e: Exception) { root = null }
    }

    fun remove() {
        h.removeCallbacks(hideRun)
        anim?.cancel(); anim = null
        try { root?.let { wm.removeView(it) } } catch (e: Exception) {}
        root = null; tv = null; ring = null
    }

    private class Ring(c: Context) : View(c) {
        var angle = 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val cx = w / 2; val s = w / 14
            p.strokeWidth = s
            val o = RectF(s, s, w - s, w - s)
            val i = RectF(s * 3.2f, s * 3.2f, w - s * 3.2f, w - s * 3.2f)
            c.save(); c.rotate(angle, cx, cx)
            p.color = 0xFF6C8CFF.toInt(); c.drawArc(o, 0f, 100f, false, p)
            p.color = 0xFFB06CFF.toInt(); c.drawArc(o, 160f, 70f, false, p)
            c.restore()
            c.save(); c.rotate(-angle * 1.6f, cx, cx)
            p.color = 0xFF4FE3C1.toInt(); c.drawArc(i, 30f, 120f, false, p)
            p.color = 0xFF6C8CFF.toInt(); c.drawArc(i, 200f, 60f, false, p)
            c.restore()
            tp.textSize = w / 4; c.drawText("B", cx, cx + tp.textSize / 3, tp)
        }
    }
}
