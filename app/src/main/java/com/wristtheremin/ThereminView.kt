package com.wristtheremin

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The round instrument face: a 270° pitch arc around the edge with the scale's notes as ticks,
 * a glowing amber dot where the hand is, the note in the middle, and a sound ring that ripples
 * with the volume.
 */
class ThereminView(context: Context) : View(context) {
    // state set by the activity every frame
    var pos = 0.5f          // 0..1 along the arc (raw hand position)
    var midi = 72f          // the pitch being played
    var level = 0f          // 0..1 smoothed loudness
    var scale = Music.scales[1]
    var echo = false
    var silentFor = 0L      // ms since the last sound, for the hint

    private val pale = Color.rgb(238, 235, 221)
    private val amber = Color.rgb(232, 165, 75)
    private val sage = Color.rgb(146, 156, 112)
    private val dim = Color.rgb(52, 58, 40)

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val oval = RectF()

    init { setBackgroundColor(Color.BLACK) }

    private fun angle(p: Float) = Math.toRadians((135.0 + 270.0 * p)).toFloat()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2
        val r = min(w, h) / 2
        val t = SystemClock.uptimeMillis() / 1000f

        // pitch arc track
        val ra = r * 0.88f
        oval.set(cx - ra, cy - ra, cx + ra, cy + ra)
        arcPaint.strokeWidth = r * 0.035f
        arcPaint.color = dim
        c.drawArc(oval, 135f, 270f, false, arcPaint)
        // lit part up to the hand, brighter when playing
        arcPaint.color = amber
        arcPaint.alpha = (70 + 185 * level).toInt().coerceIn(0, 255)
        c.drawArc(oval, 135f, 270f * pos.coerceIn(0f, 1f), false, arcPaint)

        // scale notes as ticks; C notes a bit longer
        val notes = Music.notes(scale)
        for (m in notes) {
            val a = angle((m - Music.LOW) / (Music.HIGH - Music.LOW))
            val isC = m % 12 == 0
            val r1 = r * 0.80f; val r2 = r * (if (isC) 0.72f else 0.755f)
            val on = Math.round(midi) == m && level > 0.05f
            tick.color = if (on) amber else if (scale.steps == null) dim else sage
            tick.strokeWidth = r * (if (on) 0.022f else 0.012f)
            c.drawLine(cx + cos(a) * r1, cy + sin(a) * r1, cx + cos(a) * r2, cy + sin(a) * r2, tick)
        }

        // the hand: a glowing dot on the arc
        val a = angle(pos.coerceIn(0f, 1f))
        val dx = cx + cos(a) * ra; val dy = cy + sin(a) * ra
        glow.color = amber
        glow.alpha = (60 + 140 * level).toInt()
        glow.maskFilter = BlurMaskFilter(r * 0.06f, BlurMaskFilter.Blur.NORMAL)
        c.drawCircle(dx, dy, r * (0.07f + 0.04f * level), glow)
        dot.color = amber
        c.drawCircle(dx, dy, r * 0.045f, dot)
        dot.color = pale
        c.drawCircle(dx, dy, r * 0.017f, dot)

        // sound ring: ripples with the volume, wave count follows the note
        val rr = r * 0.52f
        val amp = r * 0.055f * level
        val waves = 5 + (Math.round(midi) % 12)
        path.reset()
        val steps = 180
        for (i in 0..steps) {
            val th = i * (2 * Math.PI.toFloat()) / steps
            val rad = rr + amp * sin(th * waves + t * 6f) + amp * 0.4f * sin(th * 3 - t * 2.3f)
            val x = cx + cos(th) * rad; val y = cy + sin(th) * rad
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        ring.strokeWidth = r * 0.012f
        ring.color = if (level > 0.03f) amber else dim
        ring.alpha = (90 + 165 * level).toInt().coerceIn(0, 255)
        c.drawPath(path, ring)

        // note name and frequency
        text.typeface = Typeface.DEFAULT_BOLD
        text.textSize = r * 0.34f
        text.color = if (level > 0.05f) pale else sage
        c.drawText(Music.name(midi), cx, cy + r * 0.10f, text)
        text.typeface = Typeface.DEFAULT
        text.textSize = r * 0.085f
        text.color = sage
        if (silentFor <= 2500) c.drawText("${Music.freq(midi).toInt()} Гц", cx, cy + r * 0.27f, text)

        // echo at the top, scale at the bottom (in the gap of the arc)
        text.typeface = Typeface.DEFAULT_BOLD
        text.textSize = r * 0.075f
        text.color = if (echo) amber else dim
        c.drawText("ЭХО", cx, cy - r * 0.34f, text)
        text.textSize = r * 0.08f
        text.color = pale
        c.drawText(scale.name, cx, cy + r * 0.80f, text)

        // a gentle hint while it is silent
        if (silentFor > 2500) {
            val k = ((silentFor - 2500) / 600f).coerceIn(0f, 1f)
            text.typeface = Typeface.DEFAULT
            text.textSize = r * 0.07f
            text.color = amber
            text.alpha = (255 * k).toInt()
            c.drawText("Поверни кисть — звук", cx, cy + r * 0.25f, text)
            text.color = sage
            text.alpha = (255 * k).toInt()
            c.drawText("Подними руку — выше", cx, cy + r * 0.35f, text)
            text.alpha = 255
        }
    }
}
