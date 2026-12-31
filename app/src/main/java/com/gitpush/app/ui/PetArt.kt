package com.gitpush.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Keadaan pet pada satu frame. Semua umur dalam detik; nilai besar berarti tidak aktif.
 * Seluruh gerak dihitung dari [t], jadi tidak ada keadaan tersembunyi di dalam gambar.
 */
class PetPose(
    val t: Float,
    val stage: Int,
    val sleeping: Boolean = false,
    val hour: Float = 12f,
    val tapAge: Float = 99f,
    val evoAge: Float = 99f,
    val lookX: Float = 0f,
    val lookY: Float = 0f,
)

val PET_AURA = listOf(Color(0xFFB9C2CC), Color(0xFF6CCBA6), Color(0xFF6FA8FF), Color(0xFFE3B341), Color(0xFFC58BFF))

private val FUR = Color(0xFFF5A65B); private val FUR_LIGHT = Color(0xFFFFC682); private val FUR_DARK = Color(0xFFD9813A)
private val STRIPE = Color(0xFFC46A2B); private val CREAM = Color(0xFFFFF1DE); private val CREAM_DARK = Color(0xFFF1D3AE)
private val PINK = Color(0xFFF68C96); private val EYE = Color(0xFF241814); private val LINE = Color(0xFF8A4A24)

private const val PI2 = 6.2831855f

private fun fract(x: Float) = x - floor(x)
private fun noise(i: Int) = fract(sin(i * 127.1f + 311.7f) * 43758.547f)
private fun smooth(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
/** Naik lalu turun halus selama [len] detik mulai dari 0. */
private fun pulse(x: Float, len: Float, edge: Float = 0.25f) =
    if (x < 0f || x > len) 0f else smooth(x / edge) * smooth((len - x) / edge)

// Pendar berjari-jari 1: dibuat sekali, lalu digeser dan diskalakan per partikel.
private fun glowBrush(c: Color) = Brush.radialGradient(listOf(c, c.copy(alpha = c.alpha * 0.45f), c.copy(alpha = 0f)), Offset.Zero, 1f)
private val G_WHITE = glowBrush(Color(0xFFFFF6D8))
private val G_YELLOW = glowBrush(Color(0xFFFFC23D))
private val G_ORANGE = glowBrush(Color(0xFFFF6A1A))
private val G_RED = glowBrush(Color(0xFFC92A12))
private val G_VIOLET = glowBrush(Color(0xFF9B4DFF))
private val G_BLUE = glowBrush(Color(0xFF3D6BFF))
private val G_AURA = PET_AURA.map { glowBrush(it) }
private val G_SHADOW = glowBrush(Color(0x99000000))

private fun DrawScope.glow(b: Brush, x: Float, y: Float, rx: Float, ry: Float, alpha: Float, add: Boolean = true) {
    if (alpha <= 0.005f || rx <= 0f || ry <= 0f) return
    translate(x, y) {
        scale(rx, ry, Offset.Zero) {
            drawCircle(b, 1f, Offset.Zero, alpha = alpha.coerceAtMost(1f), blendMode = if (add) BlendMode.Plus else BlendMode.SrcOver)
        }
    }
}

private fun DrawScope.oval(c: Color, x: Float, y: Float, rx: Float, ry: Float) =
    drawOval(c, Offset(x - rx, y - ry), Size(rx * 2f, ry * 2f))

private fun DrawScope.ball(x: Float, y: Float, rx: Float, ry: Float, light: Color, base: Color, dark: Color) =
    drawOval(
        Brush.radialGradient(listOf(light, base, dark), Offset(x - rx * 0.35f, y - ry * 0.45f), (rx + ry) * 0.95f),
        Offset(x - rx, y - ry), Size(rx * 2f, ry * 2f)
    )

private fun DrawScope.curve(c: Color, w: Float, x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float) =
    drawPath(Path().apply { moveTo(x0, y0); quadraticTo(cx, cy, x1, y1) }, c, style = Stroke(w, cap = StrokeCap.Round))

/** Bintang empat ujung berkilau. */
private fun DrawScope.twinkle(x: Float, y: Float, r: Float, c: Color, alpha: Float) {
    if (alpha <= 0.02f) return
    val p = Path().apply {
        moveTo(x, y - r); quadraticTo(x, y, x + r, y); quadraticTo(x, y, x, y + r)
        quadraticTo(x, y, x - r, y); quadraticTo(x, y, x, y - r); close()
    }
    drawPath(p, c, alpha = alpha.coerceAtMost(1f), blendMode = BlendMode.Plus)
}

private fun heart(x: Float, y: Float, r: Float) = Path().apply {
    moveTo(x, y + r)
    cubicTo(x - r * 1.6f, y - r * 0.1f, x - r * 0.8f, y - r * 1.2f, x, y - r * 0.35f)
    cubicTo(x + r * 0.8f, y - r * 1.2f, x + r * 1.6f, y - r * 0.1f, x, y + r)
    close()
}

// ───────────────────────── Latar: langit mengikuti jam ─────────────────────────

private class Sky(val hour: Float, val top: Color, val low: Color)
private val SKY = listOf(
    Sky(0f, Color(0xFF080C26), Color(0xFF232C62)),
    Sky(4.5f, Color(0xFF0C1232), Color(0xFF2C356E)),
    Sky(6f, Color(0xFF414A8C), Color(0xFFF2A07A)),
    Sky(9f, Color(0xFF3F8FE0), Color(0xFFB4DDFA)),
    Sky(15.5f, Color(0xFF3F8FE0), Color(0xFFB4DDFA)),
    Sky(17.8f, Color(0xFF4B3A86), Color(0xFFFF9361)),
    Sky(19.8f, Color(0xFF080C26), Color(0xFF232C62)),
    Sky(24f, Color(0xFF080C26), Color(0xFF232C62)),
)

private fun nightAmount(h: Float) = when {
    h < 5f || h >= 19.8f -> 1f
    h < 7f -> 1f - smooth((h - 5f) / 2f)
    h > 17.3f -> smooth((h - 17.3f) / 2.5f)
    else -> 0f
}

private fun DrawScope.sky(p: PetPose, w: Float) {
    val h = p.hour.coerceIn(0f, 23.99f)
    val i = SKY.indexOfLast { h >= it.hour }.coerceIn(0, SKY.size - 2)
    val a = SKY[i]; val b = SKY[i + 1]
    val k = (h - a.hour) / (b.hour - a.hour)
    val top = lerp(a.top, b.top, k); val low = lerp(a.low, b.low, k)
    drawRect(Brush.verticalGradient(listOf(top, low), 0f, 200f), Offset.Zero, Size(w, 240f))

    val night = nightAmount(h)
    if (night > 0f) {
        for (s in 0 until 38) {
            val blink = 0.55f + 0.45f * sin(p.t * (0.8f + noise(s + 7) * 2.2f) + s)
            val x = noise(s) * w; val y = noise(s + 100) * 150f
            if (s % 9 == 0) twinkle(x, y, 3.5f + 2f * blink, Color.White, night * blink)
            else drawCircle(Color.White, 0.6f + noise(s + 3) * 0.9f, Offset(x, y), alpha = night * blink)
        }
        // bintang jatuh sesekali
        val fall = (p.t % 7.5f) / 0.8f
        if (fall < 1f) {
            val x = w * (0.95f - 0.45f * fall); val y = 14f + 60f * fall
            val a1 = night * sin(fall * 3.1416f)
            drawLine(
                Brush.linearGradient(listOf(Color.White.copy(alpha = a1), Color.White.copy(alpha = 0f)), Offset(x, y), Offset(x + 34f, y - 17f)),
                Offset(x, y), Offset(x + 34f, y - 17f), 1.8f, StrokeCap.Round
            )
        }
    }
    // matahari / bulan
    val mx = w - 46f; val my = 46f + sin(p.t * 0.4f) * 1.5f
    if (night > 0.5f) {
        glow(G_BLUE, mx, my, 52f, 52f, 0.45f * night)
        ball(mx, my, 17f, 17f, Color(0xFFFFFDF0), Color(0xFFF1ECCF), Color(0xFFC9C4A8))
        drawCircle(Color(0x33807A60), 3.4f, Offset(mx - 5f, my + 3f))
        drawCircle(Color(0x33807A60), 2.4f, Offset(mx + 6f, my - 5f))
        drawCircle(Color(0x33807A60), 1.6f, Offset(mx + 4f, my + 8f))
    } else {
        glow(G_YELLOW, mx, my, 58f + sin(p.t * 1.3f) * 3f, 58f + sin(p.t * 1.3f) * 3f, 0.55f)
        ball(mx, my, 16f, 16f, Color(0xFFFFFFF0), Color(0xFFFFE27A), Color(0xFFFFB83D))
    }
    // awan lembut yang berarak
    for (c in 0 until 3) {
        val span = w + 120f
        val x = fract(noise(c + 40) + p.t * (0.008f + c * 0.004f)) * span - 60f
        val y = 34f + c * 30f
        val al = 0.55f * (1f - night * 0.8f)
        glow(G_WHITE, x, y, 34f, 12f, al, add = false)
        glow(G_WHITE, x + 22f, y - 6f, 26f, 14f, al, add = false)
        glow(G_WHITE, x + 44f, y + 1f, 28f, 10f, al, add = false)
    }
    // bukit dua lapis dan tanah
    val far = lerp(lerp(Color(0xFF5E9E8C), Color(0xFF141C45), night), low, 0.35f)
    val near = lerp(Color(0xFF3F8A62), Color(0xFF101A38), night)
    drawPath(Path().apply {
        moveTo(0f, 182f); quadraticTo(w * 0.22f, 134f, w * 0.48f, 176f)
        quadraticTo(w * 0.74f, 140f, w, 170f); lineTo(w, 240f); lineTo(0f, 240f); close()
    }, far)
    drawPath(Path().apply {
        moveTo(0f, 204f); quadraticTo(w * 0.3f, 176f, w * 0.62f, 198f)
        quadraticTo(w * 0.85f, 212f, w, 188f); lineTo(w, 240f); lineTo(0f, 240f); close()
    }, near)
    val soil = lerp(Color(0xFF2F6E49), Color(0xFF0B1228), night)
    drawRect(Brush.verticalGradient(listOf(near.copy(alpha = 0f), soil), 196f, 240f), Offset(0f, 196f), Size(w, 44f))
    // rumput bergoyang
    for (g in 0 until 34) {
        val x = noise(g + 200) * w; val y = 208f + noise(g + 300) * 30f
        val sway = sin(p.t * 1.7f + x * 0.05f) * 2.6f
        val c = lerp(Color(0xFF7CC576), Color(0xFF2C4A63), night)
        curve(c, 1.3f, x - 2f, y, x - 2f, y - 5f, x - 4f + sway, y - 9f)
        curve(c, 1.3f, x + 1f, y, x + 1f, y - 6f, x + 3f + sway, y - 11f)
    }
}

// ───────────────────────── Efek ─────────────────────────

/** Sinar berputar dan pendar aura di belakang pet. */
private fun DrawScope.aura(p: PetPose, cx: Float) {
    val c = PET_AURA[p.stage]
    val breathe = sin(p.t * 1.9f)
    glow(G_AURA[p.stage], cx, 135f, 86f + p.stage * 8f + breathe * 5f, 86f + p.stage * 8f + breathe * 5f, 0.14f + p.stage * 0.06f)
    if (p.stage >= 2) {
        val rays = 8 + p.stage * 2
        val fill = Brush.radialGradient(listOf(c.copy(alpha = 0.30f), c.copy(alpha = 0f)), Offset.Zero, 140f)
        val wedge = Path().apply { moveTo(0f, 0f); lineTo(140f, -9f); lineTo(140f, 9f); close() }
        translate(cx, 132f) {
            for (i in 0 until rays) rotate(p.t * 9f + i * 360f / rays, Offset.Zero) {
                drawPath(wedge, fill, alpha = 0.55f + 0.45f * sin(p.t * 2f + i * 1.7f), blendMode = BlendMode.Plus)
            }
        }
    }
}

/** Api streak di tungku kecil; makin tinggi tahap makin besar. */
private fun DrawScope.flame(p: PetPose, x: Float, y: Float) {
    val violet = p.stage >= 4
    val power = if (p.sleeping) 0.55f else 1f
    val tall = (30f + p.stage * 9f) * power
    val wide = 9f + p.stage * 1.4f
    val flick = 0.85f + 0.15f * sin(p.t * 17f) * sin(p.t * 7.3f)
    glow(if (violet) G_VIOLET else G_ORANGE, x, y - tall * 0.4f, tall * 1.5f, tall * 1.4f, 0.34f * flick)
    glow(if (violet) G_VIOLET else G_ORANGE, x, y + 12f, 44f, 9f, 0.55f * flick) // pantulan di tanah
    val outer = if (violet) G_BLUE else G_RED
    val mid = if (violet) G_VIOLET else G_ORANGE
    val inner = if (violet) G_WHITE else G_YELLOW
    val n = 34 + p.stage * 5
    for (i in 0 until n) {
        val life = fract(p.t * (1.1f + noise(i) * 0.9f) + noise(i + 17))
        val spread = (noise(i + 31) - 0.5f) * 2f
        val sway = sin(p.t * 6f + i + life * 5f) * 3.5f * life
        val px = x + spread * wide * (1f - life * 0.85f) + sway
        val py = y - life * tall * (0.7f + noise(i + 5) * 0.5f)
        val r = wide * (1f - life * 0.78f)
        val b = if (life > 0.62f) outer else if (life > 0.25f) mid else inner
        val body = b !== inner
        glow(b, px, py, r * 0.95f, r * 1.3f, if (body) 0.8f * (1f - life) + 0.14f else 0.5f * (1f - life) + 0.08f, add = !body)
    }
    glow(G_WHITE, x, y - 4f, wide * 0.55f, wide * 0.75f, 0.6f * flick)
    // bara yang beterbangan
    for (i in 0 until 6 + p.stage * 2) {
        val life = fract(p.t * (0.35f + noise(i + 60) * 0.35f) + noise(i + 70))
        val ex = x + (noise(i + 80) - 0.5f) * 26f + sin(p.t * 2.4f + i * 2f) * 9f * life
        val ey = y - 6f - life * (tall + 46f)
        glow(if (violet) G_VIOLET else G_YELLOW, ex, ey, 2.6f, 2.6f, (1f - life) * power)
    }
    // tungku
    drawPath(Path().apply {
        moveTo(x - 17f, y); lineTo(x + 17f, y); quadraticTo(x + 13f, y + 14f, x, y + 14f)
        quadraticTo(x - 13f, y + 14f, x - 17f, y); close()
    }, Brush.verticalGradient(listOf(Color(0xFF8D7B70), Color(0xFF39302D)), y, y + 14f))
    drawLine(if (violet) Color(0xFFD2B0FF) else Color(0xFFFFB35C), Offset(x - 16f, y), Offset(x + 16f, y), 2.4f, StrokeCap.Round)
}

/** Kunang-kunang mengorbit; [front] memilih separuh orbit depan atau belakang. */
private fun DrawScope.fireflies(p: PetPose, cx: Float, front: Boolean) {
    val n = 5 + p.stage * 3
    for (i in 0 until n) {
        val speed = 0.35f + noise(i + 11) * 0.35f
        val ang = p.t * speed + i * PI2 / n
        if ((sin(ang) > 0f) != front) continue
        val rx = 80f + noise(i + 21) * 40f; val ry = 16f + noise(i + 41) * 16f
        val yy = 80f + noise(i + 51) * 100f + sin(p.t * 1.6f + i) * 7f
        val c = if (p.stage >= 4) G_AURA[1 + i % 4] else G_AURA[p.stage.coerceAtLeast(1)]
        val pulse = 0.45f + 0.55f * abs(sin(p.t * 2.1f + i * 1.3f))
        for (k in 3 downTo 0) { // ekor cahaya
            val a2 = ang - k * 0.09f
            val s = 1f - k * 0.2f
            glow(c, cx + cos(a2) * rx, yy + sin(a2) * ry, 6.5f * s, 6.5f * s, pulse * s * 0.8f)
        }
        drawCircle(Color.White, 1.3f, Offset(cx + cos(ang) * rx, yy + sin(ang) * ry), alpha = pulse)
    }
}

private fun DrawScope.wings(p: PetPose, lift: Float) {
    val beat = sin(p.t * if (p.tapAge < 1f) 14f else 3.1f)
    for (d in listOf(-1f, 1f)) {
        translate(100f, 130f - lift) {
            scale(d, 1f, Offset.Zero) {
                glow(G_VIOLET, 66f, -18f, 58f, 46f, 0.35f)
                for (k in 6 downTo 0) {
                    val len = 92f - k * 8f
                    rotate(-38f + k * 13f + beat * (14f - k * 1.4f), Offset(26f, 0f)) {
                        val feather = Path().apply {
                            moveTo(26f, -3f); cubicTo(26f + len * 0.45f, -14f, 26f + len * 0.85f, -10f, 26f + len, 1f)
                            cubicTo(26f + len * 0.8f, 9f, 26f + len * 0.4f, 9f, 26f, 5f); close()
                        }
                        drawPath(feather, Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE9D9FF), Color(0xFFB58CF0)), Offset(26f, 0f), Offset(26f + len, 0f)))
                        curve(Color(0x668A62C8), 0.9f, 28f, 0f, 26f + len * 0.5f, -3f, 26f + len * 0.9f, 0.5f)
                    }
                }
            }
        }
    }
}

private fun DrawScope.hearts(p: PetPose, cx: Float) {
    if (p.tapAge > 1.8f || p.sleeping) return
    for (i in 0 until 7) {
        val age = p.tapAge - i * 0.07f
        if (age < 0f) continue
        val k = (age / 1.3f).coerceAtMost(1f)
        if (k >= 1f) continue
        val side = if (i % 2 == 0) -1f else 1f
        val x = cx + side * (56f + noise(i + 90) * 38f) + sin(age * 7f + i) * 5f
        val y = 110f - k * (50f + noise(i + 95) * 40f)
        val r = (5f + noise(i + 99) * 4f) * smooth(age * 6f)
        glow(G_RED, x, y, r * 2.4f, r * 2.4f, 0.4f * (1f - k))
        drawPath(heart(x, y, r), Color(0xFFFF5C7A), alpha = 1f - k * k)
        drawCircle(Color.White, r * 0.18f, Offset(x - r * 0.45f, y - r * 0.3f), alpha = 0.8f * (1f - k))
    }
}

/** Debu saat mendarat. */
private fun DrawScope.dust(p: PetPose, cx: Float) {
    val k = (p.tapAge - 0.62f) / 0.55f
    if (k < 0f || k > 1f || p.sleeping) return
    for (i in 0 until 10) {
        val d = if (i % 2 == 0) -1f else 1f
        val x = cx + d * (34f + noise(i + 120) * 16f + k * (20f + noise(i + 130) * 30f))
        val y = 212f - k * noise(i + 140) * 16f
        glow(G_WHITE, x, y, 5f + 9f * k, 4f + 6f * k, 0.6f * (1f - k), add = false)
    }
}

private fun DrawScope.zzz(p: PetPose, cx: Float) {
    for (i in 0 until 3) {
        val k = fract(p.t * 0.32f + i / 3f)
        val s = 4f + k * 9f
        val x = cx + 46f + k * 34f + sin(k * 9f) * 4f; val y = 98f - k * 62f
        val path = Path().apply { moveTo(x, y); lineTo(x + s, y); lineTo(x, y + s); lineTo(x + s, y + s) }
        drawPath(path, Color.White, alpha = sin(k * 3.1416f), style = Stroke(1.2f + k * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Ledakan evolusi: tiang cahaya, kilat, gelombang kejut, dan percikan bergravitasi. */
private fun DrawScope.burst(p: PetPose, cx: Float, w: Float) {
    val age = p.evoAge
    if (age > 1.8f) return
    val c = PET_AURA[p.stage]; val mid = Offset(cx, 135f)
    val fade = (1f - age / 1.8f).coerceIn(0f, 1f)
    glow(G_AURA[p.stage], cx, 110f, 34f + 30f * fade, 200f, fade)
    glow(G_WHITE, cx, 135f, 60f + 120f * age, 60f + 120f * age, (1f - age * 2.2f).coerceIn(0f, 1f))
    for (r in 0 until 3) {
        val k = (age - r * 0.14f) / 0.9f
        if (k < 0f || k > 1f) continue
        val rad = 20f + 150f * (1f - (1f - k) * (1f - k))
        drawCircle(c, rad, mid, alpha = 1f - k, style = Stroke(9f * (1f - k) + 0.8f), blendMode = BlendMode.Plus)
    }
    for (i in 0 until 46) {
        val ang = noise(i + 400) * PI2
        val v = 70f + noise(i + 450) * 150f
        fun at(a: Float) = Offset(cx + cos(ang) * v * a, 135f + sin(ang) * v * a + 90f * a * a)
        val tail = at((age - 0.05f).coerceAtLeast(0f)); val head = at(age)
        val col = if (i % 3 == 0) Color.White else c
        drawLine(col, tail, head, 2.2f * fade + 0.4f, StrokeCap.Round, alpha = fade, blendMode = BlendMode.Plus)
        if (i % 4 == 0) twinkle(head.x, head.y, 7f * fade, col, fade)
    }
    drawRect(Color.White, Offset.Zero, Size(w, 240f), alpha = (0.75f - age * 4f).coerceIn(0f, 0.75f))
}

// ───────────────────────── Kucing ─────────────────────────

private class Body(val lift: Float, val sx: Float, val sy: Float)

/** Lompatan saat disentuh: ancang-ancang, melayang, mendarat, memantul. */
private fun jump(p: PetPose): Body {
    val a = p.tapAge
    if (p.sleeping || a > 1.2f) return Body(0f, 1f, 1f)
    return when {
        a < 0.14f -> { val k = sin(a / 0.14f * 1.5708f); Body(0f, 1f + 0.11f * k, 1f - 0.13f * k) }
        a < 0.62f -> {
            val k = (a - 0.14f) / 0.48f
            val stretch = abs(1f - 2f * k)
            Body(4f * (34f - p.stage * 3f) * k * (1f - k), 1f - 0.07f * stretch, 1f + 0.09f * stretch)
        }
        else -> {
            val k = a - 0.62f
            val bounce = cos(k * 22f) * (1f - k / 0.58f).coerceAtLeast(0f)
            Body(0f, 1f + 0.12f * bounce, 1f - 0.13f * bounce)
        }
    }
}

private fun DrawScope.tail(p: PetPose) {
    val speed = if (p.sleeping) 0.9f else if (p.tapAge < 1.5f) 9f else 2.4f
    val n = 22
    val xs = FloatArray(n); val ys = FloatArray(n)
    for (i in 0 until n) {
        val k = i / (n - 1f)
        val wave = sin(p.t * speed - k * 2.8f)
        if (p.sleeping) { // melingkar ke depan badan
            xs[i] = 132f + 26f * sin(k * 3.1416f) - 58f * k * k + wave * 2f * k
            ys[i] = 162f + 12f * sin(k * 2.2f) + wave * 1.5f * k
        } else {
            xs[i] = 130f + 44f * sin(k * 2.0f) + wave * 13f * k * k
            ys[i] = 163f - 70f * k * k + cos(p.t * speed - k * 2.8f) * 3f * k
        }
    }
    for (i in 0 until n) {
        val k = i / (n - 1f)
        val r = 11.5f - 3.5f * k
        val c = if (k > 0.86f) CREAM else if (i % 5 == 3) STRIPE else lerp(FUR_DARK, FUR, smooth(k * 2f))
        drawCircle(c, r, Offset(xs[i], ys[i]))
    }
    for (i in 2 until n - 2) drawCircle(Color.White, 3.2f, Offset(xs[i] - 3f, ys[i] - 3f), alpha = 0.10f)
}

private fun DrawScope.paw(x: Float, y: Float) {
    ball(x, y, 13.5f, 9f, Color.White, CREAM, CREAM_DARK)
    for (d in listOf(-4.5f, 0f, 4.5f)) curve(Color(0x80A8754C), 1.2f, x + d, y + 2f, x + d * 1.15f, y + 5f, x + d * 1.15f, y + 7.5f)
}

private fun DrawScope.torso(p: PetPose, breathe: Float) {
    scale(1f + 0.022f * breathe, 1f + 0.016f * breathe, Offset(100f, 176f)) {
        val body = Path().apply {
            moveTo(100f, 106f)
            cubicTo(130f, 106f, 143f, 132f, 143f, 152f); cubicTo(143f, 171f, 124f, 176f, 100f, 176f)
            cubicTo(76f, 176f, 57f, 171f, 57f, 152f); cubicTo(57f, 132f, 70f, 106f, 100f, 106f); close()
        }
        drawPath(body, Brush.radialGradient(listOf(FUR_LIGHT, FUR, FUR_DARK), Offset(82f, 126f), 78f))
        for (d in listOf(-1f, 1f)) {
            ball(100f + d * 31f, 159f, 18f, 17f, FUR_LIGHT, FUR, FUR_DARK)
            curve(STRIPE, 4f, 100f + d * 48f, 148f, 100f + d * 40f, 149f, 100f + d * 35f, 154f)
            curve(STRIPE, 4f, 100f + d * 49f, 157f, 100f + d * 42f, 157f, 100f + d * 37f, 161f)
            ball(100f + d * 33f, 173f, 13f, 6.5f, Color.White, CREAM, CREAM_DARK)
        }
        val bib = Path().apply {
            moveTo(78f, 124f); quadraticTo(100f, 112f, 122f, 124f)
            quadraticTo(126f, 144f, 115f, 153f); lineTo(112f, 148f); lineTo(106f, 162f); lineTo(100f, 153f)
            lineTo(94f, 162f); lineTo(88f, 148f); lineTo(85f, 153f); quadraticTo(74f, 144f, 78f, 124f); close()
        }
        drawPath(bib, Brush.verticalGradient(listOf(CREAM_DARK, Color.White, CREAM), 118f, 162f))
    }
}

private fun DrawScope.leg(x: Float) {
    drawLine(Brush.horizontalGradient(listOf(FUR_LIGHT, FUR, FUR_DARK), x - 9f, x + 9f), Offset(x, 148f), Offset(x, 168f), 17f, StrokeCap.Round)
    paw(x, 171f)
}

/** Kaki kanan terangkat saat melambai, lengkap dengan bantalan kaki. */
private fun DrawScope.waving(wave: Float, t: Float) {
    rotate(-(132f + sin(t * 13f) * 16f) * wave, Offset(117f, 144f)) {
        leg(115f)
        oval(PINK, 115f, 172f, 5f, 3.6f)
        for (d in listOf(-5f, 0f, 5f)) drawCircle(PINK, 2f, Offset(115f + d, 176.5f - abs(d) * 0.3f))
    }
}

private fun DrawScope.scarf(p: PetPose) {
    val c = PET_AURA[p.stage]
    val dark = lerp(c, Color.Black, 0.28f)
    if (p.stage == 1) {
        curve(Color(0xFFE5534B), 7f, 70f, 123f, 100f, 139f, 130f, 123f)
        val swing = sin(p.t * 3f) * 7f + if (p.tapAge < 1.5f) sin(p.tapAge * 18f) * 18f else 0f
        rotate(swing, Offset(100f, 131f)) {
            ball(100f, 139f, 8f, 8f, Color(0xFFFFF0B0), Color(0xFFE3B341), Color(0xFF9C7416))
            drawLine(Color(0xFF6B4E0C), Offset(95f, 141f), Offset(105f, 141f), 1.6f, StrokeCap.Round)
            drawCircle(Color(0xFF6B4E0C), 1.7f, Offset(100f, 143f))
        }
    }
    if (p.stage >= 2) {
        // ujung syal berkibar tertiup angin
        val w1 = sin(p.t * 3.2f) * 4f; val w2 = sin(p.t * 3.2f - 1.4f) * 8f
        val end = Path().apply {
            moveTo(74f, 124f); cubicTo(62f, 134f + w1, 50f, 132f + w1, 36f, 142f + w2)
            lineTo(42f, 150f + w2); lineTo(38f, 158f + w2)
            cubicTo(56f, 148f + w1, 68f, 152f + w1, 86f, 132f); close()
        }
        drawPath(end, Brush.linearGradient(listOf(c, dark), Offset(84f, 124f), Offset(36f, 154f)))
        curve(dark, 13f, 70f, 122f, 100f, 141f, 130f, 122f)
        curve(c, 9f, 70f, 121f, 100f, 138f, 130f, 121f)
        curve(Color.White.copy(alpha = 0.45f), 2f, 76f, 122f, 100f, 133f, 124f, 122f)
    }
}

private fun DrawScope.eye(x: Float, y: Float, open: Float, lookX: Float, lookY: Float, iris: Color) {
    val ry = 14f * open
    val shape = Path().apply { addOval(Rect(x - 11.5f, y - ry, x + 11.5f, y + ry)) }
    clipPath(shape) {
        oval(EYE, x, y, 12f, 15f)
        ball(x + lookX * 2f, y + 2f + lookY * 1.5f, 9.5f, 11.5f, lerp(iris, Color.White, 0.45f), iris, lerp(iris, Color.Black, 0.55f))
        oval(EYE, x + lookX * 4f, y + lookY * 3f, 5.2f, 8f)
        drawCircle(Color.White, 4.2f, Offset(x + 3.4f + lookX * 2f, y - 5f + lookY * 1.5f))
        drawCircle(Color.White, 2f, Offset(x - 3.8f + lookX * 2f, y + 6f + lookY * 1.5f))
        oval(Color.White.copy(alpha = 0.22f), x, y + 10f, 7f, 3f)
    }
    drawPath(shape, EYE, style = Stroke(1.6f)) // menghaluskan tepi hasil clip
    curve(EYE, 2.6f, x - 12.5f, y - ry * 0.35f, x, y - ry * 1.45f, x + 12.5f, y - ry * 0.35f)
}

private fun DrawScope.crown(p: PetPose, hy: Float) {
    val c = Path().apply {
        moveTo(78f, hy - 39f); lineTo(74f, hy - 68f); lineTo(89f, hy - 55f); lineTo(100f, hy - 76f)
        lineTo(111f, hy - 55f); lineTo(126f, hy - 68f); lineTo(122f, hy - 39f); quadraticTo(100f, hy - 47f, 78f, hy - 39f); close()
    }
    glow(G_YELLOW, 100f, hy - 55f, 40f, 30f, 0.25f + 0.1f * sin(p.t * 3f))
    drawPath(c, Brush.linearGradient(listOf(Color(0xFFFFF3B0), Color(0xFFF0BE3C), Color(0xFFB7801A), Color(0xFFFFE079)), Offset(76f, hy - 74f), Offset(124f, hy - 40f)))
    drawPath(c, Color(0xFF8A5E10), style = Stroke(1.4f, join = StrokeJoin.Round))
    for ((x, y) in listOf(74f to hy - 68f, 100f to hy - 76f, 126f to hy - 68f)) ball(x, y, 3.6f, 3.6f, Color.White, Color(0xFFFFD452), Color(0xFFB7801A))
    ball(100f, hy - 52f, 4.6f, 5.4f, Color(0xFFFFC2CC), Color(0xFFE8385A), Color(0xFF8C1030))
    ball(87f, hy - 47f, 3f, 3f, Color(0xFFC8F4FF), Color(0xFF2FA8E0), Color(0xFF10507A))
    ball(113f, hy - 47f, 3f, 3f, Color(0xFFC8F4FF), Color(0xFF2FA8E0), Color(0xFF10507A))
    val g = fract(p.t * 0.55f) * 3f
    if (g < 1f) twinkle(80f + 40f * g, hy - 62f + 12f * g, 10f * sin(g * 3.1416f), Color.White, 1f)
}

private fun DrawScope.halo(p: PetPose, y: Float) {
    val tl = Offset(68f, y - 8f); val sz = Size(64f, 15f)
    for ((w, a) in listOf(12f to 0.10f, 7f to 0.22f, 3.6f to 0.95f))
        drawOval(Color(0xFFFFE08A), tl, sz, alpha = a, style = Stroke(w), blendMode = BlendMode.Plus)
    val ang = p.t * 2.6f
    twinkle(100f + cos(ang) * 32f, y - 0.5f + sin(ang) * 7.5f, 7f, Color.White, 0.9f)
}

private fun DrawScope.head(p: PetPose, hy: Float) {
    val awake = !p.sleeping
    val happy = awake && p.tapAge < 1.5f
    val yawn = if (awake && !happy) pulse((p.t % 17f) - 12f, 1.9f, 0.5f) else 0f

    // kedipan: kadang tunggal, kadang ganda
    val cycle = floor(p.t / 3.4f).toInt()
    val local = p.t - cycle * 3.4f - 1.2f - noise(cycle + 500) * 1.4f
    fun shut(x: Float) = if (x < 0f || x > 0.18f) 0f else sin(x / 0.18f * 3.1416f)
    val blink = maxOf(shut(local), if (noise(cycle + 600) > 0.65f) shut(local - 0.26f) else 0f)
    val open = 1f - blink

    // pandangan: mengikuti sentuhan, kalau tidak berkeliling sendiri
    val seg = floor(p.t / 2.3f).toInt()
    val ease = smooth((p.t - seg * 2.3f) / 0.22f)
    fun aim(i: Int, o: Int) = (noise(i + o) - 0.5f) * 1.8f
    val follow = if (p.tapAge < 2.2f) 1f else 0f
    val lx = if (follow > 0f) p.lookX else aim(seg - 1, 700) + (aim(seg, 700) - aim(seg - 1, 700)) * ease
    val ly = if (follow > 0f) p.lookY else (aim(seg - 1, 800) + (aim(seg, 800) - aim(seg - 1, 800)) * ease) * 0.6f

    // telinga, sesekali berkedut
    for (d in listOf(-1f, 1f)) {
        val tw = pulse(((p.t + if (d > 0f) 2.9f else 0f) % 5.3f) - 3f, 0.36f, 0.09f) * sin(p.t * 38f) * 9f
        val droop = if (p.sleeping) 10f else 0f
        rotate(d * (droop + tw), Offset(100f + d * 34f, hy - 26f)) {
            val ear = Path().apply {
                moveTo(100f + d * 54f, hy - 6f); quadraticTo(100f + d * 60f, hy - 42f, 100f + d * 48f, hy - 62f)
                quadraticTo(100f + d * 45f, hy - 66f, 100f + d * 40f, hy - 61f)
                quadraticTo(100f + d * 24f, hy - 52f, 100f + d * 12f, hy - 40f); close()
            }
            drawPath(ear, Brush.verticalGradient(listOf(FUR_DARK, FUR), hy - 64f, hy - 20f))
            val inner = Path().apply {
                moveTo(100f + d * 46f, hy - 18f); quadraticTo(100f + d * 50f, hy - 40f, 100f + d * 44f, hy - 53f)
                quadraticTo(100f + d * 30f, hy - 46f, 100f + d * 22f, hy - 34f); close()
            }
            drawPath(inner, Brush.verticalGradient(listOf(Color(0xFFD9566A), Color(0xFFFFB3B8)), hy - 53f, hy - 18f))
            curve(CREAM, 1.8f, 100f + d * 40f, hy - 24f, 100f + d * 40f, hy - 33f, 100f + d * 44f, hy - 41f)
            curve(CREAM, 1.6f, 100f + d * 35f, hy - 27f, 100f + d * 33f, hy - 34f, 100f + d * 34f, hy - 39f)
        }
    }

    val face = Path().apply {
        moveTo(100f, hy - 47f)
        cubicTo(136f, hy - 47f, 158f, hy - 24f, 157f, hy + 4f)
        lineTo(167f, hy + 15f); lineTo(155f, hy + 17f); lineTo(161f, hy + 27f); lineTo(146f, hy + 28f)
        cubicTo(134f, hy + 44f, 118f, hy + 48f, 100f, hy + 48f)
        cubicTo(82f, hy + 48f, 66f, hy + 44f, 54f, hy + 28f)
        lineTo(39f, hy + 27f); lineTo(45f, hy + 17f); lineTo(33f, hy + 15f); lineTo(43f, hy + 4f)
        cubicTo(42f, hy - 24f, 64f, hy - 47f, 100f, hy - 47f); close()
    }
    drawPath(face, Brush.radialGradient(listOf(FUR_LIGHT, FUR, FUR_DARK), Offset(82f, hy - 22f), 100f))
    // cahaya tepi berwarna aura
    clipRect(120f, hy - 60f, 180f, hy + 60f) {
        drawPath(face, PET_AURA[p.stage], alpha = 0.55f, style = Stroke(2.6f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
    }
    for ((x, len) in listOf(86f to 13f, 100f to 19f, 114f to 13f))
        drawPath(Path().apply {
            moveTo(x - 4f, hy - 45f); quadraticTo(x, hy - 49f, x + 4f, hy - 45f)
            quadraticTo(x + 1f, hy - 40f, x, hy - 45f + len); quadraticTo(x - 1f, hy - 40f, x - 4f, hy - 45f); close()
        }, STRIPE)
    for (d in listOf(-1f, 1f)) {
        curve(STRIPE, 3.6f, 100f + d * 56f, hy - 6f, 100f + d * 47f, hy - 5f, 100f + d * 42f, hy - 1f)
        curve(STRIPE, 3.6f, 100f + d * 57f, hy + 3f, 100f + d * 49f, hy + 4f, 100f + d * 44f, hy + 8f)
    }
    // moncong
    ball(100f - 11f, hy + 24f, 19f, 15f, Color.White, CREAM, CREAM_DARK)
    ball(100f + 11f, hy + 24f, 19f, 15f, Color.White, CREAM, CREAM_DARK)
    oval(CREAM, 100f, hy + 30f, 20f, 13f)

    // mata
    val iris = if (p.stage == 0) Color(0xFF8A5A3C) else PET_AURA[p.stage]
    for (d in listOf(-1f, 1f)) {
        val x = 100f + d * 25f; val y = hy + 1f
        when {
            p.sleeping || yawn > 0.45f -> curve(EYE, 3.4f, x - 10f, y, x, y + 9f, x + 10f, y)
            happy -> curve(EYE, 4f, x - 10f, y + 4f, x, y - 11f, x + 10f, y + 4f)
            open < 0.18f -> curve(EYE, 3.4f, x - 11f, y, x, y + 5f, x + 11f, y)
            else -> eye(x, y, open, lx, ly, iris)
        }
        glow(G_RED, 100f + d * 42f, hy + 18f, 13f, 8f, if (happy) 0.75f else 0.4f, add = false)
    }

    // hidung dan mulut
    drawPath(Path().apply {
        moveTo(94.5f, hy + 13f); quadraticTo(100f, hy + 11f, 105.5f, hy + 13f)
        quadraticTo(103f, hy + 19f, 100f, hy + 20f); quadraticTo(97f, hy + 19f, 94.5f, hy + 13f); close()
    }, Brush.verticalGradient(listOf(Color(0xFFFFA8B0), Color(0xFFE0606E)), hy + 11f, hy + 20f))
    oval(Color.White.copy(alpha = 0.6f), 98f, hy + 14f, 2.2f, 1.2f)
    val mouth = if (happy) 1f else yawn
    if (mouth > 0.08f) {
        val deep = 9f + 13f * mouth * if (happy) 0.6f else 1f
        val m = Path().apply {
            moveTo(90f, hy + 24f); quadraticTo(100f, hy + 21f, 110f, hy + 24f)
            cubicTo(109f, hy + 24f + deep, 91f, hy + 24f + deep, 90f, hy + 24f); close()
        }
        drawPath(m, Color(0xFF5A1F24))
        clipPath(m) { oval(PINK, 100f, hy + 24f + deep * 0.75f, 8f, 5f) }
        drawPath(m, LINE, style = Stroke(1.6f, join = StrokeJoin.Round))
    } else {
        curve(LINE, 2.2f, 100f, hy + 20f, 99f, hy + 27f, 92f, hy + 26f)
        curve(LINE, 2.2f, 100f, hy + 20f, 101f, hy + 27f, 108f, hy + 26f)
    }
    // kumis
    for (d in listOf(-1f, 1f)) for (k in 0..2) {
        val jig = sin(p.t * 2.2f + k + d) * 1.6f + if (happy) sin(p.tapAge * 30f) * 2f else 0f
        val x0 = 100f + d * 28f; val y0 = hy + 20f + k * 4f
        drawCircle(LINE, 0.9f, Offset(x0, y0), alpha = 0.6f)
        curve(Color.White.copy(alpha = 0.85f), 1.1f, x0, y0, 100f + d * 54f, y0 - 6f + k * 2f, 100f + d * 76f, y0 - 9f + k * 8f + jig)
    }
    if (p.stage >= 3) crown(p, hy)
    if (p.sleeping) { // gelembung tidur
        val k = 0.5f + 0.5f * sin(p.t * 1.4f)
        val r = 4f + 8f * k
        val c = Offset(108f + r * 0.6f, hy + 17f + r * 0.5f)
        drawCircle(Color(0x66BFE6FF), r, c)
        drawCircle(Color(0xCCE8F7FF), r, c, style = Stroke(1f))
        drawCircle(Color.White, r * 0.2f, Offset(c.x - r * 0.35f, c.y - r * 0.35f))
    }
}

/** Kucing lengkap pada bidang 200 x 200, kaki menapak di y = 176. */
private fun DrawScope.cat(p: PetPose, lift: Float) {
    val breathe = sin(p.t * if (p.sleeping) 1.4f else 2.1f)
    val happy = !p.sleeping && p.tapAge < 1.5f
    // sesekali melambai
    val wave = if (p.sleeping || happy) 0f else pulse((p.t % 11f) - 6.5f, 1.7f, 0.35f)
    val hy = 84f - breathe * 1.8f + if (p.sleeping) 12f else 0f
    val tilt = if (p.sleeping) 7f + breathe
    else sin(p.t * 0.7f) * 2.4f + wave * 6f + if (happy) sin(p.tapAge * 12f) * 5f else 0f
    translate(0f, -lift) {
        tail(p)
        torso(p, breathe)
        leg(85f)
        if (wave <= 0f) leg(115f)
        rotate(tilt, Offset(100f, hy + 40f)) { head(p, hy) }
        scarf(p)
        if (wave > 0f) waving(wave, p.t)
        if (p.stage >= 4) halo(p, hy - 86f + sin(p.t * 2f) * 2f)
    }
}

// ───────────────────────── Adegan ─────────────────────────

/** Adegan penuh: tinggi 240 satuan, lebar mengikuti kanvas. */
fun DrawScope.petScene(p: PetPose) {
    val u = size.height / 240f
    if (u <= 0f) return
    val w = size.width / u
    val cx = w / 2f
    scale(u, u, Offset.Zero) {
        sky(p, w)
        aura(p, cx)
        fireflies(p, cx, front = false)
        val body = jump(p)
        val grow = 0.80f + 0.045f * p.stage
        val pop = if (p.evoAge < 1f) sin(p.evoAge * 11f) * (1f - p.evoAge) * 0.22f else 0f
        val air = 1f - body.lift / 70f
        glow(G_SHADOW, cx, 210f, 66f * grow * air, 10f * grow * air, air, add = false)
        translate(cx - 100f, 210f - 176f) {
            scale(grow * body.sx * (1f + pop), grow * body.sy * (1f + pop), Offset(100f, 176f)) {
                if (p.stage >= 4) wings(p, body.lift)
                cat(p, body.lift)
            }
        }
        flame(p, cx - (112f).coerceAtMost(cx - 30f), 198f)
        dust(p, cx)
        fireflies(p, cx, front = true)
        hearts(p, cx)
        if (p.sleeping) zzz(p, cx)
        burst(p, cx, w)
    }
}

/** Ikon diam untuk daftar tahap. */
fun DrawScope.petIcon(stage: Int) {
    val u = size.minDimension / 200f
    scale(u, u, Offset.Zero) {
        translate((size.width / u - 200f) / 2f, 4f) { cat(PetPose(t = 0.4f, stage = stage), 0f) }
    }
}
