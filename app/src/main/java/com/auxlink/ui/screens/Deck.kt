package com.auxlink.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auxlink.audio.LevelMeter
import com.auxlink.bt.SinkVerdict
import com.auxlink.data.ReceiverStatus
import com.auxlink.ui.components.BigKey
import com.auxlink.ui.components.GlassButton
import com.auxlink.ui.components.JogWheel
import com.auxlink.ui.components.Label
import com.auxlink.ui.components.LcdScreen
import com.auxlink.ui.components.LockToggle
import com.auxlink.ui.components.PillKey
import com.auxlink.ui.components.RoundIconKey
import com.auxlink.ui.components.StereoMeter
import com.auxlink.ui.components.TagBox
import com.auxlink.ui.components.TimelineStrip
import com.auxlink.ui.components.VolumeRocker
import com.auxlink.ui.components.Well
import com.auxlink.ui.components.WhiteCapsule
import com.auxlink.ui.components.press
import com.auxlink.ui.components.tri
import com.auxlink.ui.theme.Ax
import com.auxlink.ui.theme.mono

enum class Panel { NONE, SYSTEM, DIAG, INFO }

/** Everything the deck can ask the host to do. */
interface DeckActions {
    fun playPause()
    fun stopPlayback()
    fun next()
    fun previous()
    fun pair()
    fun volume(delta: Int)
    fun testTone()
    fun reprobe()
    fun toggleMeter()
    fun toggleAutoStart()
    fun showPanel(p: Panel)
}

data class DeckModel(
    val status: ReceiverStatus,
    val levels: LevelMeter.Levels,
    val history: FloatArray,
    val meterOn: Boolean,
    val toneActive: Boolean,
    val autoStart: Boolean,
    val now: Long,
    val panel: Panel,
)

/** Design canvas in dp; the whole deck is scaled uniformly to fit, like the reference render. */
private const val W = 840f
private const val H = 392f

@Composable
fun Deck(m: DeckModel, a: DeckActions, panelContent: @Composable (Panel) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Ax.Body), contentAlignment = Alignment.Center) {
        val s = minOf(maxWidth.value / W, maxHeight.value / H)
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * s, d.fontScale)) {
            Box(Modifier.size(W.dp, H.dp)) { DeckCanvas(m, a, panelContent) }
        }
    }
}

@Composable
private fun DeckCanvas(m: DeckModel, a: DeckActions, panelContent: @Composable (Panel) -> Unit) {
    val st = m.status
    val elapsed = if (st.connectedSince > 0) (m.now - st.connectedSince) / 1000 else 0L
    val volFrac = if (st.musicVolumeMax > 0) st.musicVolume.toFloat() / st.musicVolumeMax else 0f
    val blink = (m.now / 500) % 2 == 0L

    // ---- Timeline strip with glass ends -------------------------------------------------------
    TimelineStrip(
        history = m.history,
        elapsedSec = elapsed,
        samplesPerSec = 10f,
        modifier = Modifier.offset(16.dp, 12.dp).size(808.dp, 92.dp),
    )
    GlassButton(90.dp, a::previous, Modifier.offset(4.dp, 13.dp)) {
        Canvas(Modifier.size(40.dp, 22.dp)) {
            tri(Color.White, size.width * 0.34f, center.y, size.height * 0.62f, left = true)
            tri(Color.White, size.width * 0.70f, center.y, size.height * 0.62f, left = true)
        }
    }
    GlassButton(90.dp, a::next, Modifier.offset(746.dp, 13.dp)) {
        Canvas(Modifier.size(40.dp, 22.dp)) {
            tri(Color.White, size.width * 0.32f, center.y, size.height * 0.62f, left = false)
            tri(Color.White, size.width * 0.68f, center.y, size.height * 0.62f, left = false)
        }
    }

    // ---- LCD well -----------------------------------------------------------------------------
    Well(Modifier.offset(20.dp, 116.dp).size(424.dp, 168.dp), radius = 22.dp) {
        val (dot, word) = when {
            !st.btEnabled -> Ax.TextFaint to "BT OFF"
            st.source != null && st.streaming -> Ax.Rec to "PLAY"
            st.source != null -> Color.White to "LINK"
            st.discoverable -> (if (blink) Ax.Rec else Ax.RecDeep) to "PAIR"
            st.verdict == SinkVerdict.READY -> Color(0xFF9A9A9E) to "READY"
            st.verdict == SinkVerdict.UNKNOWN -> Color(0xFF9A9A9E) to "PROBE"
            else -> Ax.Warn to "NO SINK"
        }
        val title = when {
            st.source != null -> "${st.source.name.uppercase().take(14)} ▸ ${st.adapterName.take(13)}"
            st.adapterName.isNotBlank() -> st.adapterName
            else -> "AUXLINK"
        }
        val annotation = when {
            !st.auxConnected -> "SPK!"
            st.format != null && st.source != null -> st.format.label()
            else -> "AUX"
        }
        LcdScreen(
            dotColor = dot, status = word, title = title,
            counter = "%d.%02d.%02d".format(elapsed / 3600, elapsed / 60 % 60, elapsed % 60),
            annotation = annotation, batteryPct = st.batteryPct, charging = st.charging,
            modifier = Modifier.offset(8.dp, 8.dp).size(270.dp, 152.dp),
        )
        VolumeRocker(volFrac, { a.volume(+1) }, { a.volume(-1) }, Modifier.offset(292.dp, 16.dp).size(42.dp, 136.dp))
        val lvl = if (m.meterOn) m.levels.peakDb else -60f
        StereoMeter(lvl, if (m.meterOn) m.levels.rmsDb.coerceAtLeast(lvl - 4f) else -60f, Modifier.offset(346.dp, 12.dp).size(64.dp, 146.dp))
    }

    // ---- Pill row -----------------------------------------------------------------------------
    Well(Modifier.offset(20.dp, 292.dp).size(424.dp, 58.dp), radius = 29.dp) {
        Row(Modifier.fillMaxSize().padding(5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PillKey("BACK", false, { a.showPanel(Panel.NONE) }, Modifier.weight(1f).fillMaxHeight(), sub = "HOME")
            PillKey("SYSTEM", m.panel == Panel.SYSTEM, { a.showPanel(if (m.panel == Panel.SYSTEM) Panel.NONE else Panel.SYSTEM) }, Modifier.weight(1f).fillMaxHeight())
            PillKey("DIAG", m.panel == Panel.DIAG, { a.showPanel(if (m.panel == Panel.DIAG) Panel.NONE else Panel.DIAG) }, Modifier.weight(1f).fillMaxHeight())
        }
    }

    // ---- Bottom-left: white capsule = AUX test tone ------------------------------------------
    WhiteCapsule(a::testTone, m.toneActive, Modifier.offset(26.dp, 357.dp).size(76.dp, 34.dp).let { it }) { c ->
        val p = Path()
        val steps = 24
        for (i in 0..steps) {
            val x = size.width * i / steps
            val y = center.y - kotlin.math.sin(i / steps.toFloat() * 2 * Math.PI).toFloat() * size.height * 0.42f
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, c, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
    }

    // ---- Bottom-centre small round keys -------------------------------------------------------
    Row(Modifier.offset(268.dp, 356.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RoundIconKey(34.dp, a::reprobe) { c ->   // sliders + spark: re-run probe
            val w = size.width
            listOf(0.15f, 0.5f, 0.85f).forEachIndexed { i, fx ->
                drawLine(c, Offset(w * fx, size.height), Offset(w * fx, size.height * 0.25f), 1.4.dp.toPx())
                drawLine(c, Offset(w * fx - 3f, size.height * (0.45f + i * 0.15f)), Offset(w * fx + 3f, size.height * (0.45f + i * 0.15f)), 1.4.dp.toPx())
            }
            drawCircle(c, 1.4.dp.toPx(), Offset(w * 0.85f, 1.dp.toPx()))
        }
        RoundIconKey(34.dp, a::toggleMeter, lit = m.meterOn) { c ->   // waveform: meters on/off
            val hs = listOf(0.3f, 0.7f, 1f, 0.55f, 0.85f, 0.4f, 0.2f)
            hs.forEachIndexed { i, h ->
                val x = size.width * (i + 0.5f) / hs.size
                drawLine(c, Offset(x, center.y - size.height * h / 2), Offset(x, center.y + size.height * h / 2), 1.3.dp.toPx(), StrokeCap.Round)
            }
        }
        RoundIconKey(34.dp, { a.showPanel(if (m.panel == Panel.DIAG) Panel.NONE else Panel.DIAG) }, lit = m.panel == Panel.DIAG) { c ->
            drawRoundRect(c, Offset(0f, 0f), Size(size.width, size.height * 0.78f), CornerRadius(5f))
            val p = Path().apply {
                moveTo(size.width * 0.25f, size.height * 0.7f); lineTo(size.width * 0.25f, size.height); lineTo(size.width * 0.5f, size.height * 0.7f); close()
            }
            drawPath(p, c)
            drawCircle(Ax.Body, 1.6.dp.toPx(), Offset(size.width * 0.36f, size.height * 0.4f))
            drawCircle(Ax.Body, 1.6.dp.toPx(), Offset(size.width * 0.64f, size.height * 0.4f))
        }
    }

    // ---- Centre transport keys ----------------------------------------------------------------
    BigKey(96.dp, red = false, active = false, onClick = a::stopPlayback, modifier = Modifier.offset(456.dp, 114.dp)) {
        val q = size.minDimension * 0.22f
        drawRoundRect(Color(0xFFF2F2F2), Offset(center.x - q / 2, center.y - q / 2), Size(q, q), CornerRadius(q * 0.18f))
    }
    Label("STOP", Modifier.offset(476.dp, 216.dp).width(56.dp))
    TagBox("U", st.charging, Ax.Ok, Modifier.offset(560.dp, 118.dp))

    BigKey(96.dp, red = true, active = st.discoverable, onClick = a::pair, modifier = Modifier.offset(456.dp, 246.dp)) { g ->
        drawCircle(Ax.Rec.copy(alpha = g), size.minDimension * 0.13f)
        drawCircle(Color.White.copy(alpha = 0.25f * g), size.minDimension * 0.04f, Offset(center.x - size.minDimension * 0.04f, center.y - size.minDimension * 0.05f))
    }
    Label(if (st.discoverable) "VISIBLE" else "PAIR", Modifier.offset(462.dp, 348.dp).width(84.dp))
    TagBox("A", st.auxConnected, Ax.Text, Modifier.offset(560.dp, 352.dp))

    // ---- Jog wheel ------------------------------------------------------------------------------
    JogWheel(
        playing = st.streaming,
        upperText = "${st.pairedSources} PAIRED  ⊕",
        lowerText = st.format?.let { "${it.sampleRate / 1000.0}".removeSuffix(".0") + "/16" } ?: "SBC",
        volume = volFrac,
        onCenter = a::playPause,
        onTurn = { a.volume(it) },
        modifier = Modifier.offset(574.dp, 112.dp).size(270.dp, 270.dp),
    )
    // info pill (top-right) and auto-start lock (bottom-right)
    Box(
        Modifier.offset(770.dp, 116.dp).size(52.dp, 30.dp).clip(RoundedCornerShape(50)).background(Ax.Panel)
            .press { a.showPanel(if (m.panel == Panel.INFO) Panel.NONE else Panel.INFO) },
        contentAlignment = Alignment.Center,
    ) { BasicText("i", style = mono(15.sp, FontWeight.SemiBold, if (m.panel == Panel.INFO) Ax.Rec else Ax.Text)) }
    Canvas(Modifier.offset(782.dp, 338.dp).size(30.dp, 8.dp)) {
        drawLine(Ax.TextDim, Offset(0f, size.height), Offset(size.width, size.height), 1.5f)
        drawLine(Ax.TextDim, Offset(size.width * 0.7f, 0f), Offset(size.width, size.height), 1.5f)
    }
    LockToggle(m.autoStart, a::toggleAutoStart, Modifier.offset(770.dp, 352.dp))

    // ---- Overlay panel (over the LCD well + centre keys) ---------------------------------------
    if (m.panel != Panel.NONE) {
        Box(
            Modifier.offset(20.dp, 116.dp).size(560.dp, 168.dp).clip(RoundedCornerShape(22.dp)).background(Ax.Panel)
                .padding(8.dp),
        ) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Ax.LcdTop, Color(0xFF12181B), Color(0xFF26323A)))),
            ) { panelContent(m.panel) }
        }
    }
}

/** Small reusable rows for the LCD-styled panels. */
@Composable
fun PanelRow(key: String, value: String, valueColor: Color = Ax.Text, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.padding(vertical = 2.dp).let { if (onClick != null) it.press(onClick) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(key, Modifier.width(210.dp), style = mono(11.sp, FontWeight.Normal, Ax.TextDim))
        BasicText(value, style = mono(11.sp, FontWeight.Medium, valueColor))
    }
}

@Composable
fun PanelColumn(content: @Composable () -> Unit) =
    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
