package com.gitpush.app

import android.content.Context
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.delay

/** Streak login harian: bertambah sekali per hari, kembali ke 1 jika ada hari terlewat. */
object Streak {
    fun touch(c: Context, today: Long): Pair<Int, Int> {
        val p = c.getSharedPreferences("gp", 0)
        val last = p.getLong("st_day", -1L)
        var n = p.getInt("st_n", 0)
        var best = p.getInt("st_best", 0)
        if (today > last) {
            n = if (today - last == 1L) n + 1 else 1
            best = maxOf(best, n)
            p.edit().putLong("st_day", today).putInt("st_n", n).putInt("st_best", best).apply()
        }
        return n to best
    }
}

private val STAGES = listOf(1 to "Bayi", 3 to "Anak", 7 to "Remaja", 30 to "Legenda", 100 to "Mitos")

private val SAY = listOf("Meong! 🐾", "Semangat push hari ini!", "Purrr… elus lagi dong", "Build-nya hijau, kan?", "Jangan lupa mampir besok ya")

@Composable
fun StreakPet() {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(1000) } }
    val day = now.toLocalDate().toEpochDay()
    val (n, best) = remember(day) { Streak.touch(ctx, day) }

    val stage = STAGES.indexOfLast { n >= it.first }.coerceAtLeast(0)
    val next = STAGES.getOrNull(stage + 1)
    val sleeping = now.hour >= 23 || now.hour < 5
    val left = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).seconds.coerceAtLeast(0)

    // Jam animasi dalam detik. Hanya dibaca di dalam Canvas, jadi tidak memicu rekomposisi.
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Cfg.anim) {
        if (!Cfg.anim) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos {
            // dibatasi supaya gerak tidak melompat setelah aplikasi dijeda
            clock.floatValue += ((it - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = it
        }
    }
    val tapAt = remember { mutableFloatStateOf(-100f) }
    val evoAt = remember { mutableFloatStateOf(-100f) }
    var lookX by remember { mutableFloatStateOf(0f) }
    var lookY by remember { mutableFloatStateOf(0f) }
    var taps by remember { mutableIntStateOf(0) }
    var bubble by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf("") }   // teks tetap ada selama animasi keluar
    LaunchedEffect(taps) { if (taps > 0) { delay(2200); bubble = "" } }
    var view by remember(stage) { mutableIntStateOf(stage) }
    fun evolve() {
        if (!Cfg.anim) return
        if (Cfg.haptic) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        evoAt.floatValue = clock.floatValue
    }
    LaunchedEffect(stage) {
        val p = ctx.getSharedPreferences("gp", 0)
        if (stage > p.getInt("st_seen", 0)) evolve()
        p.edit().putInt("st_seen", stage).apply()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(rad(22))).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(240.dp).clip(RoundedCornerShape(rad(18)))) {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { pos ->
                            if (Cfg.haptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lookX = ((pos.x - size.width / 2f) / (size.width / 3f)).coerceIn(-1f, 1f)
                            lookY = ((pos.y - size.height / 2f) / (size.height / 3f)).coerceIn(-1f, 1f)
                            tapAt.floatValue = clock.floatValue
                            val h = LocalDateTime.now().hour
                            bubble = if (h >= 23 || h < 5) "Zzz… lima menit lagi" else SAY[taps % SAY.size]
                            shown = bubble
                            taps++
                        }
                    }
                ) {
                    val t = clock.floatValue
                    petScene(
                        PetPose(
                            t = t, stage = view, sleeping = sleeping, hour = now.hour + now.minute / 60f,
                            tapAge = if (Cfg.anim) t - tapAt.floatValue else 99f,
                            evoAge = if (Cfg.anim) t - evoAt.floatValue else 99f,
                            lookX = lookX, lookY = lookY,
                        )
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = bubble.isNotEmpty(),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                    enter = fadeIn() + scaleIn(initialScale = 0.6f),
                    exit = fadeOut() + scaleOut(targetScale = 0.8f)
                ) {
                    Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(0.94f)).padding(horizontal = 12.dp, vertical = 7.dp)) {
                        T(shown, 12, FontWeight.Bold, Color(0xFF241814), max = 1)
                    }
                }
            }
            if (view > stage) T("${STAGES[view].second} · hari ${STAGES[view].first}", 12, FontWeight.Bold, PET_AURA[view], max = 1)
            T("$n hari", 30, FontWeight.Bold, P.ink, max = 1)
            T("${STAGES[stage].second} · terbaik $best", 12, color = P.mute, max = 1)
            if (next != null) {
                val from = STAGES[stage].first
                val frac = ((n - from).toFloat() / (next.first - from)).coerceIn(0.04f, 1f)
                Box(Modifier.padding(top = 12.dp, bottom = 6.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(P.accent.copy(0.18f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(CircleShape).background(P.accent))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    T(STAGES[stage].second, 11, color = P.mute)
                    T("${next.second} · ${next.first}", 11, color = P.mute)
                }
            }
            T("%02d:%02d:%02d".format(left / 3600, left % 3600 / 60, left % 60), 13, color = P.ink, family = Mono, max = 1)
        }
        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(rad(22))).padding(6.dp)) {
            STAGES.forEachIndexed { i, (from, name) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .background(if (i == view) PET_AURA[i].copy(0.20f) else Color.Transparent)
                        .pressable { view = i; evolve() }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.height(64.dp), contentAlignment = Alignment.BottomCenter) {
                        Canvas(Modifier.size((38 + i * 6).dp).alpha(if (i <= stage) 1f else 0.4f)) { petIcon(i) }
                    }
                    T(name, 11, FontWeight.Bold, P.ink, max = 1)
                    T("Hari $from", 9, color = P.mute, max = 1)
                }
            }
        }
    }
}
