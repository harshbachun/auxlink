package com.auxlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.auxlink.bt.ProbeReport
import com.auxlink.bt.SinkVerdict
import com.auxlink.data.EventLog
import com.auxlink.data.ReceiverStatus
import com.auxlink.ui.components.press
import com.auxlink.ui.theme.Ax
import com.auxlink.ui.theme.mono

data class SystemModel(
    val deviceName: String,
    val autoStart: Boolean,
    val forceBt: Boolean,
    val pinVolume: Boolean,
    val pinnedPct: Int,
    val autoPlay: Boolean,
    val batteryExempt: Boolean,
    val serviceRunning: Boolean,
)

interface SystemActions {
    fun rename(name: String)
    fun setAutoStart(v: Boolean)
    fun setForceBt(v: Boolean)
    fun setPinVolume(v: Boolean)
    fun setAutoPlay(v: Boolean)
    fun openBatterySettings()
    fun openHuaweiLaunchManager()
    fun openBluetoothSettings()
    fun toggleService()
}

@Composable
private fun Chip(text: String, on: Boolean? = null, onClick: () -> Unit) {
    val c = when (on) { true -> Ax.Ok; false -> Ax.TextDim; null -> Ax.Text }
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF))
            .border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(50))
            .press(onClick).padding(horizontal = 9.dp, vertical = 3.dp),
    ) { BasicText(text, style = mono(10.5.sp, FontWeight.Medium, c)) }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, Modifier.width(220.dp), style = mono(11.sp, FontWeight.Normal, Ax.TextDim))
        Chip(if (value) "ON" else "OFF", value) { onChange(!value) }
    }
}

@Composable
fun SystemPanel(m: SystemModel, a: SystemActions) {
    var name by remember(m.deviceName) { mutableStateOf(m.deviceName) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)) {
        BasicText("SYSTEM", style = mono(12.sp, FontWeight.SemiBold, Ax.Text))
        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("BLUETOOTH NAME", Modifier.width(140.dp), style = mono(11.sp, FontWeight.Normal, Ax.TextDim))
            BasicTextField(
                value = name, onValueChange = { name = it.take(32) }, singleLine = true,
                textStyle = mono(12.sp, FontWeight.Medium, Ax.Text), cursorBrush = SolidColor(Ax.Rec),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { a.rename(name.trim()) }),
                modifier = Modifier.width(220.dp).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Box(Modifier.width(8.dp))
            Chip("APPLY") { a.rename(name.trim()) }
        }
        Toggle("AUTO-START ON BOOT", m.autoStart, a::setAutoStart)
        Toggle("KEEP BLUETOOTH ON", m.forceBt, a::setForceBt)
        Toggle("SET VOLUME ON CONNECT (${m.pinnedPct}%)", m.pinVolume, a::setPinVolume)
        Toggle("AUTO-PLAY WHEN IPHONE CONNECTS", m.autoPlay, a::setAutoPlay)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(if (m.batteryExempt) "BATTERY: UNRESTRICTED" else "BATTERY: RESTRICT OFF ›", m.batteryExempt, a::openBatterySettings)
            Chip("HUAWEI APP LAUNCH ›", null, a::openHuaweiLaunchManager)
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("BT SETTINGS ›", null, a::openBluetoothSettings)
            Chip(if (m.serviceRunning) "STOP SERVICE" else "START SERVICE", m.serviceRunning, a::toggleService)
        }
    }
}

@Composable
fun DiagPanel(probe: ProbeReport?, status: ReceiverStatus, onShare: () -> Unit, onReprobe: () -> Unit) {
    val log by EventLog.entries.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val vc = when (probe?.verdict) {
                SinkVerdict.READY -> Ax.Ok
                SinkVerdict.DISABLED, SinkVerdict.ABSENT -> Ax.Rec
                else -> Ax.Warn
            }
            BasicText("SINK: ${probe?.verdict?.label ?: "PROBING…"}", style = mono(12.sp, FontWeight.SemiBold, vc))
            Box(Modifier.weight(1f))
            Chip("RE-PROBE", null, onReprobe)
            Box(Modifier.width(6.dp))
            Chip("SHARE REPORT", null, onShare)
        }
        Box(Modifier.padding(top = 4.dp))
        probe?.lines?.forEach { l ->
            PanelRow(
                l.key.uppercase(), l.value,
                when (l.ok) { true -> Ax.Ok; false -> Ax.Rec; null -> Ax.Text },
            )
        }
        PanelRow("AUX OUTPUT", if (status.auxConnected) status.auxLabel else "NOT PLUGGED (speaker)", if (status.auxConnected) Ax.Ok else Ax.Warn)
        PanelRow("POWER", (if (status.charging) "CHARGING" else "BATTERY") + " · ${status.batteryPct}% · ${"%.1f".format(status.batteryTempC)}°C")
        BasicText("EVENTS", Modifier.padding(top = 8.dp, bottom = 2.dp), style = mono(12.sp, FontWeight.SemiBold, Ax.Text))
        log.takeLast(60).asReversed().forEach { e ->
            BasicText(e.line(), style = mono(10.sp, FontWeight.Normal, Color(0xFFBFC6CA), 0.sp))
        }
    }
}

@Composable
fun InfoPanel() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)) {
        BasicText("AUXLINK — BLUETOOTH ▸ AUX RECEIVER", style = mono(12.sp, FontWeight.SemiBold, Ax.Text))
        val lines = listOf(
            "PAIR (red key)    make this phone visible for 5 min, then pick it on the iPhone",
            "STOP              pause the iPhone (AVRCP)",
            "◀◀ / ▶▶           previous / next track",
            "WHEEL             centre = play/pause · drag the rim = media volume",
            "+ / −             media volume (line level into the car)",
            "WHITE KEY         L-then-R test tone through the 3.5 mm jack",
            "U lit             USB power present      A lit   AUX cable detected",
            "LOCK              auto-start the receiver after boot",
            "DIAG              sink capability probe + event log (share it)",
            "",
            "If DIAG says SINK PRESENT BUT DISABLED / NOT IN ROM, this firmware cannot",
            "receive Bluetooth audio without system changes — see docs/ in the repo.",
        )
        lines.forEach { BasicText(it, style = mono(10.5.sp, FontWeight.Normal, Color(0xFFC9CED1), 0.sp)) }
    }
}
