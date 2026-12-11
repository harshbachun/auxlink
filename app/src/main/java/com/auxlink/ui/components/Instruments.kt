package com.auxlink.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auxlink.ui.theme.Ax
import com.auxlink.ui.theme.mono
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Timeline strip: live output-mix envelope scrolling into a red playhead, a time ruler below and
 * a dB scale on the right — the top bar of the reference.
 * [history] holds envelope samples (0..1), newest last, captured at ~[samplesPerSec].
 */
@Composable
fun TimelineStrip(
    history: FloatArray,
    elapsedSec: Long,
    samplesPerSec: Float,
    modifier: Modifier = Modifier,
) {
    val tm = rememberTextMeasurer()
    val small = mono(9.5.sp, FontWeight.Normal, Color(0xFFBDBDC0), 0.3.sp)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(Ax.Strip, cornerRadius = CornerRadius(h * 0.28f))
        val head = w * 0.505f
        val top = h * 0.16f
        val rulerY = h * 0.80f
        val mid = (top + rulerY) / 2
        val amp = (rulerY - top) * 0.46f
        // grid rows
        listOf(top, (top + mid) / 2 + 4f, mid + amp * 0.55f).forEach { y ->
            drawLine(Color(0xFF1E1E20), Offset(w * 0.08f, y), Offset(w * 0.92f, y), 1f)
        }
        drawLine(Color(0xFF1E1E20), Offset(w * 0.08f, rulerY - 2f), Offset(w * 0.92f, rulerY - 2f), 1f)

        // waveform bars, newest at the playhead
        val step = 3.2.dp.toPx()
        val start = w * 0.115f
        val n = ((head - start) / step).toInt()
        for (i in 0 until n) {
            val idx = history.size - 1 - i
            val v = if (idx >= 0) history[idx] else 0f
            val x = head - 3f - i * step
            val a = (0.18f + v * 1.1f).coerceAtMost(1f)
            val hh = (amp * (0.04f + v)).coerceAtMost(amp)
            drawLine(Color.White.copy(alpha = a), Offset(x, mid - hh), Offset(x, mid + hh), 1.3.dp.toPx(), StrokeCap.Round)
        }
        // ruler ticks + labels (seconds of connection time)
        val pxPerSec = step * samplesPerSec
        val labelEvery = 5
        val firstSec = elapsedSec - ((head - start) / pxPerSec).toLong() - 1
        val lastSec = elapsedSec + ((w * 0.92f - head) / pxPerSec).toLong() + 1
        for (s in firstSec..lastSec) {
            if (s < 0) continue
            val x = head + (s - elapsedSec) * pxPerSec
            if (x < w * 0.12f || x > w * 0.905f) continue
            if (s % labelEvery == 0L) {
                val t = "%02d:%02d".format(s / 60 % 100, s % 60)
                val r = tm.measure(t, small)
                drawText(r, topLeft = Offset(x - r.size.width / 2, rulerY + 2.dp.toPx()))
            } else {
                drawLine(Color(0xFF6A6A6E), Offset(x, rulerY + 5.dp.toPx()), Offset(x, rulerY + 9.dp.toPx()), 1.2f)
            }
        }
        // dB scale
        listOf("dB/0" to top, "-10" to (top + mid) / 2 + 4f, "-10" to mid + amp * 0.55f).forEach { (t, y) ->
            val r = tm.measure(t, small)
            drawText(r, topLeft = Offset(w * 0.905f - r.size.width, y - r.size.height - 1f))
        }
        // playhead
        drawLine(Ax.Rec, Offset(head, h * 0.08f), Offset(head, rulerY + 6.dp.toPx()), 1.6.dp.toPx())
        drawCircle(Ax.Rec, 3.6.dp.toPx(), Offset(head, h * 0.08f))
    }
}

/** The glass LCD: status line, source name, big elapsed counter and a right-hand annotation. */
@Composable
fun LcdScreen(
    dotColor: Color,
    status: String,
    title: String,
    counter: String,
    annotation: String,
    batteryPct: Int,
    charging: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(Ax.LcdTop, Color(0xFF161C20), Ax.LcdBottom)))
            .border(
                1.5.dp,
                Brush.verticalGradient(listOf(Color(0xFF6A6A70), Color(0xFF2A2A2E), Color(0xFF8A9AA2))),
                RoundedCornerShape(14.dp),
            ),
    ) {
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.padding(end = 7.dp).size(9.dp)) {
                    drawCircle(dotColor)
                    drawCircle(Color.White.copy(alpha = 0.35f), size.minDimension * 0.18f, Offset(center.x - 2f, center.y - 2f))
                }
                BasicText(status, style = mono(13.sp, FontWeight.Medium, Ax.Text))
                Box(Modifier.weight(1f))
                Battery(batteryPct, charging)
            }
            BasicText(title, Modifier.padding(top = 4.dp), style = mono(13.sp, FontWeight.Medium, Ax.Text), maxLines = 1)
            Box(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(counter, style = mono(36.sp, FontWeight.Normal, Color(0xFFF4F6F7), (-0.5).sp), maxLines = 1)
                Box(Modifier.weight(1f))
                BasicText(annotation, Modifier.padding(bottom = 6.dp), style = mono(13.sp, FontWeight.Medium, Color(0xFFE6E9EA)))
            }
        }
        // glass sheen
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.Transparent), endY = size.height * 0.45f))
        }
    }
}


@Composable
private fun Battery(pct: Int, charging: Boolean) {
    Canvas(Modifier.size(22.dp, 10.dp)) {
        val w = size.width - 2.dp.toPx()
        drawRoundRect(Color.White, Offset.Zero, Size(w, size.height), CornerRadius(2f), style = Stroke(1.2f))
        drawRect(Color.White, Offset(w, size.height * 0.3f), Size(2.dp.toPx(), size.height * 0.4f))
        val f = if (pct < 0) 0.5f else pct / 100f
        drawRect(if (charging) Ax.Ok else Color.White, Offset(2f, 2f), Size((w - 4f) * f, size.height - 4f))
    }
}

/** Vertical +/− rocker: a pill with a lit segment showing media volume. */
@Composable
fun VolumeRocker(level: Float, onUp: () -> Unit, onDown: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF050505))
            .border(1.dp, Color(0xFF2E2E30), RoundedCornerShape(50)),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth().press(onUp), contentAlignment = Alignment.Center) {
                BasicText("+", style = mono(22.sp, FontWeight.Normal, Ax.Text))
            }
            Canvas(Modifier.weight(1.4f).fillMaxWidth().padding(horizontal = 7.dp)) {
                drawRoundRect(Color(0xFF1C1C1E), cornerRadius = CornerRadius(8f))
                val fh = size.height * level.coerceIn(0f, 1f)
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color(0xFF3C3C40), Color(0xFF2A2A2D))),
                    Offset(0f, size.height - fh), Size(size.width, fh), CornerRadius(8f),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth().press(onDown), contentAlignment = Alignment.Center) {
                BasicText("−", style = mono(22.sp, FontWeight.Normal, Ax.Text))
            }
        }
    }
}

/** Twin dashed bar meter with 0 / −12 / −60 scale. */
@Composable
fun StereoMeter(leftDb: Float, rightDb: Float, modifier: Modifier = Modifier) {
    val tm = rememberTextMeasurer()
    val st = mono(9.5.sp, FontWeight.Normal, Color(0xFFBDBDC0), 0.sp)
    Canvas(modifier) {
        val top = 8.dp.toPx()
        val bottom = size.height - 16.dp.toPx()
        val xL = size.width * 0.22f
        val xR = size.width * 0.80f
        fun yOf(db: Float) = top + (bottom - top) * (-db.coerceIn(-60f, 0f) / 60f)
        listOf("0" to 0f, "-12" to -12f, "-60" to -60f).forEach { (t, db) ->
            val r = tm.measure(t, st)
            val y = yOf(db)
            drawText(r, topLeft = Offset(size.width / 2 - r.size.width / 2, y - r.size.height / 2))
            if (db == -12f) drawLine(Color(0xFF4A4A4E), Offset(size.width * 0.05f, y - r.size.height / 2 - 2f), Offset(size.width * 0.95f, y - r.size.height / 2 - 2f), 1f)
        }
        val seg = 3.dp.toPx()
        listOf(xL to leftDb, xR to rightDb).forEach { (x, db) ->
            var y = bottom
            val lit = yOf(db)
            while (y > top) {
                val on = y >= lit
                drawLine(
                    if (on) Color.White else Color(0xFF2A2A2D),
                    Offset(x, y), Offset(x, y - seg * 0.6f), 2.2.dp.toPx(),
                )
                y -= seg
            }
        }
        listOf("L" to xL, "R" to xR).forEach { (t, x) ->
            val r = tm.measure(t, st)
            drawText(r, topLeft = Offset(x - r.size.width / 2, size.height - r.size.height))
        }
    }
}

/**
 * The big black jog wheel. Center key = play/pause. Dragging around the rim turns the volume
 * (the two diagonal index lines rotate with it). Curved annotations mirror "3 TRACKS" / "96/24".
 */
@Composable
fun JogWheel(
    playing: Boolean,
    upperText: String,
    lowerText: String,
    volume: Float,
    onCenter: () -> Unit,
    onTurn: (steps: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tm = rememberTextMeasurer()
    val st = mono(10.sp, FontWeight.Normal, Color(0xFFCFCFD2), 0.6.sp)
    val turn by rememberUpdatedState(onTurn)
    var accum by remember { mutableFloatStateOf(0f) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    var lastAngle = 0f
                    detectDragGestures(
                        onDragStart = { p -> lastAngle = atan2(p.y - size.height / 2f, p.x - size.width / 2f) },
                        onDrag = { change, _ ->
                            val p = change.position
                            val a = atan2(p.y - size.height / 2f, p.x - size.width / 2f)
                            var d = a - lastAngle
                            if (d > PI) d -= (2 * PI).toFloat()
                            if (d < -PI) d += (2 * PI).toFloat()
                            lastAngle = a
                            accum += d
                            val stepRad = (PI / 10).toFloat()   // 18° per volume step
                            while (accum > stepRad) { turn(1); accum -= stepRad }
                            while (accum < -stepRad) { turn(-1); accum += stepRad }
                        },
                    )
                },
        ) {
            val r = size.minDimension / 2
            drawCircle(Color(0xFF060606), r)
            drawCircle(Color(0xFF1A1A1B), r, style = Stroke(1.dp.toPx()))
            val rot = -45f + volume * 90f
            rotate(rot) {
                val inner = r * 0.38f
                for (k in listOf(0f, 180f)) {
                    val a = Math.toRadians((k - 45).toDouble())
                    drawLine(
                        Color(0xFF3A3A3D),
                        Offset(center.x + cos(a).toFloat() * inner, center.y + sin(a).toFloat() * inner),
                        Offset(center.x + cos(a).toFloat() * r * 0.8f, center.y + sin(a).toFloat() * r * 0.8f),
                        1.4.dp.toPx(),
                    )
                }
            }
            // rotated annotations along the other diagonal
            rotate(-58f) {
                val t = tm.measure(upperText, st)
                drawText(t, topLeft = Offset(center.x - t.size.width / 2, center.y - r * 0.62f))
            }
            rotate(-58f) {
                val t = tm.measure(lowerText, st)
                drawText(t, topLeft = Offset(center.x - t.size.width / 2, center.y + r * 0.52f))
            }
            // outer side dots
            drawCircle(Color(0xFF6A6A6E), 3.dp.toPx(), Offset(center.x - r - 10.dp.toPx(), center.y), style = Stroke(1.2f))
            drawCircle(Color(0xFF6A6A6E), 3.dp.toPx(), Offset(center.x + r + 10.dp.toPx(), center.y))
        }
        // center key
        Box(
            Modifier
                .fillMaxSize(0.34f)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF1C1C1E), Color(0xFF0A0A0B))))
                .border(2.dp, Color(0xFF2C2C2F), androidx.compose.foundation.shape.CircleShape)
                .press(onCenter),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                listOf(-90f, 0f, 90f, 180f).forEach { deg ->
                    val a = Math.toRadians(deg.toDouble())
                    drawCircle(Color(0xFF55555A), 1.6.dp.toPx(), Offset(center.x + cos(a).toFloat() * r * 0.78f, center.y + sin(a).toFloat() * r * 0.78f))
                }
                if (playing) pauseGlyph(Color(0xFFF2F2F2)) else playGlyph(Color(0xFFF2F2F2))
            }
        }
    }
}
