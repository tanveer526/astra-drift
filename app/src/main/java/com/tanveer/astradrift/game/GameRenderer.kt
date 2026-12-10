package com.tanveer.astradrift.game

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class SkyStar(
    val nx: Float,
    val ny: Float,
    val size: Float,
    val phase: Float,
    val parallax: Float,
    val color: Long,
    val bright: Boolean
)

private class GroundDash(val nx: Float, val depth: Float, val length: Float, val phase: Float)

/**
 * Draws the whole game scene. Stateless with respect to gameplay: everything is
 * read from [engine] and the viewport size captured by [resize].
 */
class GameRenderer(private val engine: GameEngine) {

    private var w = 0f
    private var h = 0f
    private var u = 1f

    private val skyStars = ArrayList<SkyStar>(180)
    private val dashes = ArrayList<GroundDash>(48)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val violet = Color(0xFF9C7BFF)
    private val light = Color(0xFFFFF1D6)
    private val cyan = Color(0xFF6FE6FF)
    private val gold = Color(0xFFFFC96B)
    private val ink = Color(0xFF05030C)

    fun resize(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        if (width == w && height == h && skyStars.isNotEmpty()) return
        w = width
        h = height
        u = width

        skyStars.clear()
        val rnd = Random(90210)
        repeat(170) {
            val bright = rnd.nextFloat() < 0.16f
            val color = when (rnd.nextInt(7)) {
                0 -> 0xFFBFE9FFL
                1 -> 0xFFD8C8FFL
                2 -> 0xFFFFF3D9L
                else -> 0xFFFFFFFFL
            }
            skyStars.add(
                SkyStar(
                    nx = rnd.nextFloat(),
                    ny = rnd.nextFloat() * 0.78f,
                    size = u * (if (bright) 0.0022f + rnd.nextFloat() * 0.0022f else 0.0008f + rnd.nextFloat() * 0.0012f),
                    phase = rnd.nextFloat() * 6.283f,
                    parallax = 0.012f + rnd.nextFloat() * 0.075f,
                    color = color,
                    bright = bright
                )
            )
        }

        dashes.clear()
        repeat(46) {
            dashes.add(
                GroundDash(
                    nx = rnd.nextFloat(),
                    depth = 0.03f + rnd.nextFloat() * 0.32f,
                    length = 0.05f + rnd.nextFloat() * 0.16f,
                    phase = rnd.nextFloat() * 6.283f
                )
            )
        }
    }

    fun draw(scope: DrawScope, @Suppress("UNUSED_PARAMETER") tick: Int) {
        if (w <= 0f || h <= 0f) return
        val e = engine
        val t = e.time
        val groundY = e.groundY

        // ---- sky ----------------------------------------------------------
        scope.drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0xFF04030B),
                0.42f to Color(0xFF0D0722),
                0.72f to Color(0xFF160B34),
                1f to Color(0xFF1D0D3F)
            ),
            size = Size(w, h)
        )

        drawNebula(scope, w * 0.74f, h * 0.18f, w * 0.62f, 0xFF6A3BD0, 0.20f, t * 0.05f)
        drawNebula(scope, w * 0.16f, h * 0.40f, w * 0.52f, 0xFF2E7FA8, 0.14f, 1.7f - t * 0.04f)
        drawNebula(scope, w * 0.88f, h * 0.60f, w * 0.46f, 0xFFB23A9B, 0.10f, 3.1f + t * 0.03f)

        // ---- stars --------------------------------------------------------
        val travel = e.travel
        for (s in skyStars) {
            val shift = (travel * s.parallax) % w
            var x = s.nx * w - shift
            if (x < 0f) x += w
            val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 1.7f + s.phase))
            val y = s.ny * h
            if (s.bright) {
                scope.drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color(s.color).copy(alpha = 0.30f * tw),
                        1f to Color.Transparent,
                        center = Offset(x, y),
                        radius = s.size * 4.5f
                    ),
                    radius = s.size * 4.5f,
                    center = Offset(x, y)
                )
            }
            scope.drawCircle(
                Color(s.color).copy(alpha = minOf(1f, 0.35f + 0.65f * tw)),
                radius = s.size,
                center = Offset(x, y)
            )
            if (s.bright && tw > 0.85f) {
                // tiny cross sparkle
                scope.drawLine(
                    Color(s.color).copy(alpha = 0.5f),
                    Offset(x - s.size * 3f, y),
                    Offset(x + s.size * 3f, y),
                    strokeWidth = u * 0.0009f
                )
                scope.drawLine(
                    Color(s.color).copy(alpha = 0.5f),
                    Offset(x, y - s.size * 3f),
                    Offset(x, y + s.size * 3f),
                    strokeWidth = u * 0.0009f
                )
            }
        }

        // ---- shooting stars ----------------------------------------------
        for (m in e.meteors) {
            val a = (m.life / m.maxLife).coerceIn(0f, 1f)
            val tailX = m.x - m.vx * 0.14f
            val tailY = m.y - m.vy * 0.14f
            scope.drawLine(
                brush = Brush.linearGradient(
                    0f to Color.Transparent,
                    1f to Color(0xFFDFF4FF).copy(alpha = 0.85f * a),
                    start = Offset(tailX, tailY),
                    end = Offset(m.x, m.y)
                ),
                start = Offset(tailX, tailY),
                end = Offset(m.x, m.y),
                strokeWidth = u * 0.0026f,
                cap = StrokeCap.Round
            )
            scope.drawCircle(Color(0xFFFFFFFF).copy(alpha = 0.9f * a), u * 0.0022f, Offset(m.x, m.y))
        }

        // ---- distant planet ----------------------------------------------
        drawPlanet(scope, t)

        // ---- ground -------------------------------------------------------
        val hillShift = travel / u
        val farPath = Path().apply {
            moveTo(0f, h)
            var x = 0f
            val step = u * 0.03f
            while (x <= w + step) {
                val y = groundY - u * 0.010f -
                    sin(x / u * 3.0f + hillShift * 0.15f) * u * 0.020f -
                    sin(x / u * 1.2f - hillShift * 0.06f) * u * 0.012f
                lineTo(x, y)
                x += step
            }
            lineTo(w, h)
            close()
        }
        scope.drawPath(farPath, Color(0xFF170C33))
        scope.drawPath(farPath, Color(0xFF4A2C86).copy(alpha = 0.28f), style = Stroke(u * 0.0014f))

        val nearPath = Path().apply {
            moveTo(0f, h)
            var x = 0f
            val step = u * 0.02f
            while (x <= w + step) {
                val y = groundY + u * 0.004f -
                    sin(x / u * 5.1f - hillShift * 0.42f) * u * 0.008f -
                    sin(x / u * 2.2f + hillShift * 0.2f) * u * 0.005f
                lineTo(x, y)
                x += step
            }
            lineTo(w, h)
            close()
        }
        scope.drawPath(nearPath, Color(0xFF0A0518))

        // horizon glow
        scope.drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.55f to Color(0xFF8E6BFF).copy(alpha = 0.20f),
                1f to Color(0xFFC9B6FF).copy(alpha = 0.30f),
                startY = groundY - u * 0.11f,
                endY = groundY
            ),
            topLeft = Offset(0f, groundY - u * 0.11f),
            size = Size(w, u * 0.11f)
        )
        scope.drawLine(
            Color(0xFFB49BFF).copy(alpha = 0.35f),
            Offset(0f, groundY + u * 0.0015f),
            Offset(w, groundY + u * 0.0015f),
            strokeWidth = u * 0.009f
        )
        scope.drawLine(
            Color(0xFFE4DAFF).copy(alpha = 0.75f),
            Offset(0f, groundY),
            Offset(w, groundY),
            strokeWidth = u * 0.0018f
        )

        // surface speed marks
        for (d in dashes) {
            val shift = (travel * 0.9f) % (w * 1.4f)
            var x = d.nx * w - shift
            x = ((x % (w * 1.4f)) + w * 1.4f) % (w * 1.4f)
            val y = groundY + d.depth * u * 0.55f
            val alpha = (0.05f + 0.10f * (0.5f + 0.5f * sin(t * 2f + d.phase)))
            scope.drawLine(
                Color(0xFF8E6BFF).copy(alpha = alpha),
                Offset(x, y),
                Offset(x + d.length * u, y),
                strokeWidth = u * 0.0016f,
                cap = StrokeCap.Round
            )
        }

        // ---- world (shaken on impact) ------------------------------------
        val sx = sin(t * 91f) * e.shake * u * 0.012f
        val sy = cos(t * 77f) * e.shake * u * 0.009f
        scope.drawContext.canvas.save()
        scope.drawContext.canvas.translate(sx, sy)

        for (o in e.obstacles) {
            when (o.kind) {
                Obstacle.Kind.SPIRE -> drawSpire(scope, o)
                Obstacle.Kind.VOIDLING -> drawVoidling(scope, o, t)
            }
        }

        for (s in e.stars) {
            if (!s.taken) drawStarPickup(scope, s, t)
        }

        for (p in e.particles) {
            val a = (p.life / p.maxLife).coerceIn(0f, 1f)
            scope.drawCircle(
                Color(p.color).copy(alpha = a * 0.9f),
                radius = p.size * (0.35f + 0.75f * a),
                center = Offset(p.x, p.y)
            )
        }

        if (e.state != RunState.OVER) drawComet(scope, t)

        drawPopups(scope)

        scope.drawContext.canvas.restore()

        // ---- full-screen effects -----------------------------------------
        scope.drawRect(
            brush = Brush.radialGradient(
                0f to Color.Transparent,
                0.62f to Color.Transparent,
                1f to Color(0xCC000000),
                center = Offset(w * 0.5f, h * 0.46f),
                radius = h * 0.75f
            ),
            size = Size(w, h)
        )
        if (e.flash > 0.01f) {
            scope.drawRect(Color(0xFFFF7E9C).copy(alpha = e.flash * 0.30f), size = Size(w, h))
        }
    }

    private fun drawNebula(
        scope: DrawScope, cx: Float, cy: Float, radius: Float,
        color: Long, alpha: Float, drift: Float
    ) {
        val x = cx + sin(drift) * radius * 0.08f
        val y = cy + cos(drift * 0.8f) * radius * 0.05f
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to Color(color).copy(alpha = alpha),
                0.55f to Color(color).copy(alpha = alpha * 0.45f),
                1f to Color.Transparent,
                center = Offset(x, y),
                radius = radius
            ),
            radius = radius,
            center = Offset(x, y)
        )
    }

    private fun drawPlanet(scope: DrawScope, t: Float) {
        val r = u * 0.135f
        val cx = w * 0.79f
        val cy = h * 0.125f + sin(t * 0.35f) * u * 0.004f

        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF7C57D6).copy(alpha = 0.22f),
                1f to Color.Transparent,
                center = Offset(cx, cy),
                radius = r * 2.6f
            ),
            radius = r * 2.6f,
            center = Offset(cx, cy)
        )

        scope.withTransform({ rotate(-16f, Offset(cx, cy)) }) {
            scope.drawOval(
                color = Color(0xFFA98CFF).copy(alpha = 0.30f),
                topLeft = Offset(cx - r * 1.85f, cy - r * 0.52f),
                size = Size(r * 3.7f, r * 1.04f),
                style = Stroke(width = u * 0.0035f)
            )
            scope.drawOval(
                color = Color(0xFFCDB8FF).copy(alpha = 0.14f),
                topLeft = Offset(cx - r * 2.15f, cy - r * 0.62f),
                size = Size(r * 4.3f, r * 1.24f),
                style = Stroke(width = u * 0.0018f)
            )
        }

        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF4A2E7E),
                0.7f to Color(0xFF241347),
                1f to Color(0xFF0C0720),
                center = Offset(cx - r * 0.35f, cy - r * 0.35f),
                radius = r * 1.5f
            ),
            radius = r,
            center = Offset(cx, cy)
        )
        scope.drawCircle(
            Color(0xFFB79BFF).copy(alpha = 0.45f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = u * 0.0018f)
        )
        // faint craters
        scope.drawCircle(Color(0xFF1A0E33).copy(alpha = 0.55f), r * 0.16f, Offset(cx - r * 0.30f, cy + r * 0.18f))
        scope.drawCircle(Color(0xFF1A0E33).copy(alpha = 0.45f), r * 0.11f, Offset(cx + r * 0.28f, cy - r * 0.26f))
        scope.drawCircle(Color(0xFF1A0E33).copy(alpha = 0.35f), r * 0.08f, Offset(cx + r * 0.10f, cy + r * 0.42f))
    }

    private fun drawSpire(scope: DrawScope, o: Obstacle) {
        val left = o.x
        val right = o.x + o.width
        val base = engine.groundY
        val top = base - o.height
        val cx = left + o.width * 0.5f

        // aura behind crystal
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to violet.copy(alpha = 0.20f),
                1f to Color.Transparent,
                center = Offset(cx, base - o.height * 0.62f),
                radius = o.width * 2.4f
            ),
            radius = o.width * 2.4f,
            center = Offset(cx, base - o.height * 0.62f)
        )

        val path = Path().apply {
            moveTo(left, base)
            lineTo(left + o.width * 0.10f, base - o.height * 0.50f)
            lineTo(left + o.width * 0.30f, base - o.height * 0.68f)
            lineTo(left + o.width * 0.48f, top)
            lineTo(left + o.width * 0.64f, base - o.height * 0.58f)
            lineTo(left + o.width * 0.84f, base - o.height * 0.78f)
            lineTo(right, base - o.height * 0.20f)
            lineTo(right, base)
            close()
        }
        scope.drawPath(
            path,
            Brush.verticalGradient(
                0f to Color(0xFF452476),
                0.55f to Color(0xFF251149),
                1f to Color(0xFF0F0722),
                startY = top,
                endY = base
            )
        )
        scope.drawPath(path, violet.copy(alpha = 0.60f), style = Stroke(width = u * 0.0022f))

        // inner edge light
        scope.drawLine(
            Color(0xFFD9C8FF).copy(alpha = 0.38f),
            Offset(left + o.width * 0.48f, top + o.height * 0.03f),
            Offset(left + o.width * 0.30f, base - o.height * 0.70f),
            strokeWidth = u * 0.0018f,
            cap = StrokeCap.Round
        )
        scope.drawLine(
            Color(0xFFD9C8FF).copy(alpha = 0.22f),
            Offset(left + o.width * 0.84f, base - o.height * 0.78f),
            Offset(right, base - o.height * 0.20f),
            strokeWidth = u * 0.0014f,
            cap = StrokeCap.Round
        )

        // tip glint
        scope.drawCircle(light.copy(alpha = 0.85f), u * 0.0045f, Offset(left + o.width * 0.48f, top))
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFFFFF6DE).copy(alpha = 0.55f),
                1f to Color.Transparent,
                center = Offset(left + o.width * 0.48f, top),
                radius = u * 0.028f
            ),
            radius = u * 0.028f,
            center = Offset(left + o.width * 0.48f, top)
        )
    }

    private fun drawVoidling(scope: DrawScope, o: Obstacle, t: Float) {
        val cx = o.x + o.width * 0.5f
        val cy = o.centerY
        val r = o.width * 0.5f

        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to cyan.copy(alpha = 0.30f),
                0.6f to cyan.copy(alpha = 0.10f),
                1f to Color.Transparent,
                center = Offset(cx, cy),
                radius = r * 3.1f
            ),
            radius = r * 3.1f,
            center = Offset(cx, cy)
        )
        scope.drawCircle(Color(0xFF07040F), radius = r, center = Offset(cx, cy))
        scope.drawCircle(cyan.copy(alpha = 0.85f), radius = r * 0.96f, center = Offset(cx, cy), style = Stroke(u * 0.0028f))

        // rotating arc dashes
        scope.withTransform({ rotate(t * 130f, Offset(cx, cy)) }) {
            for (i in 0 until 3) {
                scope.drawArc(
                    color = cyan.copy(alpha = 0.55f),
                    startAngle = i * 120f + 12f,
                    sweepAngle = 54f,
                    useCenter = false,
                    topLeft = Offset(cx - r * 1.34f, cy - r * 1.34f),
                    size = Size(r * 2.68f, r * 2.68f),
                    style = Stroke(width = u * 0.0018f, cap = StrokeCap.Round)
                )
            }
        }

        // eye
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFFE8FDFF),
                0.35f to Color(0xFF9DECFF).copy(alpha = 0.9f),
                1f to Color.Transparent,
                center = Offset(cx, cy),
                radius = r * 0.7f
            ),
            radius = r * 0.7f,
            center = Offset(cx, cy)
        )
        scope.drawCircle(Color(0xFFFFFFFF), radius = r * 0.18f, center = Offset(cx, cy))

        // orbiting shard
        val a = t * 2.6f + o.phase
        val ox = cx + cos(a) * r * 1.75f
        val oy = cy + sin(a) * r * 1.75f
        scope.drawCircle(gold.copy(alpha = 0.9f), r * 0.12f, Offset(ox, oy))
    }

    private fun drawStarPickup(scope: DrawScope, s: StarPickup, t: Float) {
        val r = u * 0.017f
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to gold.copy(alpha = 0.35f),
                1f to Color.Transparent,
                center = Offset(s.x, s.y),
                radius = r * 2.4f
            ),
            radius = r * 2.4f,
            center = Offset(s.x, s.y)
        )
        scope.withTransform({ rotate(t * 70f + s.phase * 57.3f, Offset(s.x, s.y)) }) {
            scope.drawPath(starPath(s.x, s.y, r), gold)
        }
        scope.drawCircle(Color(0xFFFFF3D2), radius = r * 0.20f, center = Offset(s.x, s.y))
    }

    private fun drawComet(scope: DrawScope, t: Float) {
        val e = engine
        val px = e.playerX
        val py = if (e.state == RunState.READY) e.playerY + sin(t * 1.8f) * u * 0.008f else e.playerY
        val r = e.radius
        val tilt = (e.playerVY / (u * 3.4f)).coerceIn(-0.55f, 0.55f)

        // halo
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFFFFF3DA).copy(alpha = 0.30f),
                0.45f to Color(0xFFB18CFF).copy(alpha = 0.18f),
                1f to Color.Transparent,
                center = Offset(px, py),
                radius = r * 3.6f
            ),
            radius = r * 3.6f,
            center = Offset(px, py)
        )

        scope.withTransform({ rotate(tilt * 32f, Offset(px, py)) }) {
            val tailLen = r * (3.1f + e.speedFactor * 0.55f)
            val tail = Path().apply {
                moveTo(px - r * 0.1f, py - r * 0.52f)
                cubicTo(
                    px - tailLen * 0.32f, py - r * 1.15f,
                    px - tailLen * 0.72f, py - r * 0.55f,
                    px - tailLen, py
                )
                cubicTo(
                    px - tailLen * 0.72f, py + r * 0.55f,
                    px - tailLen * 0.32f, py + r * 1.15f,
                    px - r * 0.1f, py + r * 0.52f
                )
                close()
            }
            scope.drawPath(
                tail,
                Brush.horizontalGradient(
                    0f to Color(0x00C9A6FF),
                    0.45f to Color(0x66B18CFF),
                    0.85f to Color(0xCCFFE9BC),
                    1f to Color(0xFFFFF6E6),
                    startX = px - tailLen,
                    endX = px
                )
            )

            scope.drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFFFFFBF2),
                    0.55f to Color(0xFFFFE2AE),
                    1f to Color(0x33FFD489),
                    center = Offset(px, py),
                    radius = r * 1.5f
                ),
                radius = r * 1.5f,
                center = Offset(px, py)
            )
            scope.drawCircle(Color(0xFFFFFFFF), radius = r * 0.56f, center = Offset(px, py))
        }

        // orbiting guard ring
        scope.withTransform({ rotate(t * 55f, Offset(px, py)) }) {
            scope.drawArc(
                color = Color(0xFFD3C4FF).copy(alpha = 0.45f),
                startAngle = 0f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(px - r * 1.65f, py - r * 1.65f),
                size = Size(r * 3.3f, r * 3.3f),
                style = Stroke(width = u * 0.0016f, cap = StrokeCap.Round)
            )
            scope.drawArc(
                color = Color(0xFF9DECFF).copy(alpha = 0.35f),
                startAngle = 180f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(px - r * 1.65f, py - r * 1.65f),
                size = Size(r * 3.3f, r * 3.3f),
                style = Stroke(width = u * 0.0016f, cap = StrokeCap.Round)
            )
        }
    }

    private fun drawPopups(scope: DrawScope) {
        for (p in engine.popups) {
            val a = (p.life / 0.7f).coerceIn(0f, 1f)
            textPaint.textSize = u * 0.042f
            textPaint.color = p.color.toInt()
            textPaint.alpha = (255 * a).toInt().coerceIn(0, 255)
            scope.drawContext.canvas.nativeCanvas.drawText(p.text, p.x, p.y, textPaint)
        }
    }

    private fun starPath(cx: Float, cy: Float, r: Float): Path {
        val inner = r * 0.16f
        return Path().apply {
            moveTo(cx, cy - r)
            quadraticBezierTo(cx + inner, cy - inner, cx + r, cy)
            quadraticBezierTo(cx + inner, cy + inner, cx, cy + r)
            quadraticBezierTo(cx - inner, cy + inner, cx - r, cy)
            quadraticBezierTo(cx - inner, cy - inner, cx, cy - r)
            close()
        }
    }
}
