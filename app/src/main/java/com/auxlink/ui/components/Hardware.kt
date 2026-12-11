package com.auxlink.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auxlink.ui.theme.Ax
import com.auxlink.ui.theme.mono

/** Click without ripple, with a subtle press-scale like a physical key. */
@Composable
fun Modifier.press(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    return this
        .scale(if (pressed) 0.96f else 1f)
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

/** Recessed black well (the panels that hold the LCD, the pills, the jog wheel). */
@Composable
fun Well(modifier: Modifier = Modifier, radius: Dp = 22.dp, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(Ax.Panel)
            .border(1.dp, Brush.verticalGradient(listOf(Color(0xFF050505), Ax.PanelEdge)), RoundedCornerShape(radius)),
        content = content,
    )
}

/** Frosted-glass round key with a chromatic rim (the two ends of the timeline strip). */
@Composable
fun GlassButton(size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .size(size)
            .press(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            drawCircle(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.10f),
                    0.7f to Color.White.copy(alpha = 0.16f),
                    1f to Color.White.copy(alpha = 0.30f),
                    center = center, radius = r,
                ), r,
            )
            // chromatic rim: faint cyan on the left, warm on the right, bright at the top
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        Color(0x55FFFFFF), Color(0x2266E0FF), Color(0x55FFFFFF), Color(0x22FFB070),
                        Color(0x99FFFFFF), Color(0x55FFFFFF),
                    ),
                ), r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()),
            )
            drawArc(
                Color.White.copy(alpha = 0.35f), 200f, 140f, false,
                topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                size = Size(this.size.width - 8.dp.toPx(), this.size.height - 8.dp.toPx()),
                style = Stroke(1.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        content()
    }
}

/** Big glossy transport key — STOP (graphite) or REC (red) variant. */
@Composable
fun BigKey(
    size: Dp,
    red: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: DrawScope.(Float) -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "glow")
    Box(modifier.size(size).press(onClick)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            // outer bezel
            drawCircle(Brush.verticalGradient(listOf(Color(0xFF3A3A3C), Color(0xFF0C0C0C))), r)
            drawCircle(Color(0xFF070707), r * 0.93f)
            // dome
            val dome = if (red) listOf(Color(0xFF6A1A1E), Color(0xFF2A0709), Color(0xFF14090A))
            else listOf(Color(0xFF5A5A5E), Color(0xFF1E1E20), Color(0xFF0E0E0F))
            drawCircle(
                Brush.radialGradient(dome, center = Offset(center.x, center.y - r * 0.45f), radius = r * 1.25f),
                r * 0.86f,
            )
            // specular highlight
            drawOval(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                    startY = center.y - r * 0.8f, endY = center.y - r * 0.1f),
                topLeft = Offset(center.x - r * 0.55f, center.y - r * 0.78f),
                size = Size(r * 1.1f, r * 0.6f),
            )
            glyph(if (active) glow else 1f)
        }
    }
}

/** Small square letter tag (U / M in the reference) — lit when its condition holds. */
@Composable
fun TagBox(letter: String, lit: Boolean, litColor: Color = Ax.Text, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(17.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (lit) litColor.copy(alpha = 0.18f) else Color(0xFF2E2E30))
            .border(1.dp, if (lit) litColor.copy(alpha = 0.8f) else Color(0xFF4A4A4E), RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(letter, style = mono(10.sp, FontWeight.SemiBold, if (lit) litColor else Ax.TextDim))
    }
}

/** Dark pill key used in the BACK / SYSTEM / EFFECT row. */
@Composable
fun PillKey(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, sub: String? = null) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (sub != null) Color.Transparent
                else if (selected) Ax.PillHi else Ax.Pill,
            )
            .then(if (selected && sub == null) Modifier.border(1.dp, Color(0xFF55555A), RoundedCornerShape(50)) else Modifier)
            .press(onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (sub == null) {
            BasicText(label, style = mono(14.sp, FontWeight.Medium, if (selected) Ax.Text else Color(0xFFD8D8DA)))
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(label, style = mono(14.sp, FontWeight.Medium, Ax.Text))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(9.dp).height(2.dp).background(Ax.TextDim))
                    BasicText(" $sub", style = mono(13.sp, FontWeight.Normal, Ax.TextDim))
                }
            }
        }
    }
}

/** Small dark round key with a line icon (the three keys below the pill row). */
@Composable
fun RoundIconKey(size: Dp = 36.dp, onClick: () -> Unit, lit: Boolean = false, icon: DrawScope.(Color) -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF2E2E30), Color(0xFF141415))))
            .border(1.dp, if (lit) Ax.Text.copy(alpha = 0.6f) else Color(0xFF38383B), CircleShape)
            .press(onClick),
    ) {
        Canvas(Modifier.fillMaxSize().padding(size * 0.28f)) { icon(if (lit) Ax.Text else Color(0xFFCFCFD2)) }
    }
}

/** White capsule with a black glyph (flag key, bottom-left in the reference). */
@Composable
fun WhiteCapsule(onClick: () -> Unit, active: Boolean, modifier: Modifier = Modifier, icon: DrawScope.(Color) -> Unit) {
    Box(
        modifier
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(Brush.verticalGradient(listOf(Color(0xFFF7F7F7), Color(0xFFD9D9DB))))
            .press(onClick),
    ) {
        Canvas(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 11.dp)) {
            icon(if (active) Ax.Rec else Color(0xFF111111))
        }
    }
}

/** Lock-style slide toggle (bottom-right in the reference). */
@Composable
fun LockToggle(on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 56.dp, height = 30.dp)
            .clip(RoundedCornerShape(50))
            .background(Ax.Panel)
            .border(1.dp, Ax.PanelEdge, RoundedCornerShape(50))
            .press(onToggle),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = size.height
            val knobR = h * 0.38f
            val kx = if (on) size.width - h / 2 else h / 2
            drawCircle(
                Brush.linearGradient(listOf(Color(0xFFF2F2F2), Color(0xFF6E6E72), Color(0xFFDADADA)),
                    start = Offset(kx - knobR, center.y - knobR), end = Offset(kx + knobR, center.y + knobR)),
                knobR, Offset(kx, center.y),
            )
            drawCircle(Color(0xFF2B2B2D), knobR * 0.35f, Offset(kx, center.y))
            // padlock glyph on the free side
            val lx = if (on) h * 0.62f else size.width - h * 0.62f
            val c = if (on) Ax.Text else Ax.TextDim
            val bw = h * 0.28f
            drawRoundRect(c, Offset(lx - bw / 2, center.y - bw * 0.15f), Size(bw, bw * 0.8f), CornerRadius(2f))
            drawArc(c, 180f, 180f, false, Offset(lx - bw * 0.32f, center.y - bw * 0.6f), Size(bw * 0.64f, bw * 0.9f),
                style = Stroke(h * 0.05f))
        }
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, size: Int = 15, color: Color = Ax.Text) {
    BasicText(text, modifier, style = mono(size.sp, FontWeight.Medium, color, 0.8.sp).copy(textAlign = TextAlign.Center))
}

// ---- Glyphs --------------------------------------------------------------------------------

fun DrawScope.playGlyph(c: Color, scale: Float = 1f) {
    val w = size.minDimension * 0.42f * scale
    val p = Path().apply {
        moveTo(center.x - w * 0.42f, center.y - w * 0.55f)
        lineTo(center.x + w * 0.62f, center.y)
        lineTo(center.x - w * 0.42f, center.y + w * 0.55f)
        close()
    }
    drawPath(p, c)
}

fun DrawScope.pauseGlyph(c: Color) {
    val w = size.minDimension * 0.10f
    val h = size.minDimension * 0.42f
    drawRoundRect(c, Offset(center.x - w * 1.7f, center.y - h / 2), Size(w, h), CornerRadius(3f))
    drawRoundRect(c, Offset(center.x + w * 0.7f, center.y - h / 2), Size(w, h), CornerRadius(3f))
}

fun DrawScope.tri(c: Color, cx: Float, cy: Float, w: Float, left: Boolean) {
    val d = if (left) -1 else 1
    val p = Path().apply {
        moveTo(cx - d * w * 0.5f, cy - w * 0.55f)
        lineTo(cx + d * w * 0.5f, cy)
        lineTo(cx - d * w * 0.5f, cy + w * 0.55f)
        close()
    }
    drawPath(p, c)
}

@Composable
fun Spacer2(w: Dp = 0.dp, h: Dp = 0.dp) = Box(Modifier.size(w, h))

@Composable
fun RowCentered(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { content() }
