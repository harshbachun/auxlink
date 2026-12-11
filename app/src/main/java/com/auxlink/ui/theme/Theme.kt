package com.auxlink.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.auxlink.R

/** Palette sampled from the reference device render. */
object Ax {
    val Body = Color(0xFF1E1E1F)        // device chassis
    val BodyEdge = Color(0xFF2C2C2E)
    val Panel = Color(0xFF0E0E0F)       // recessed black wells
    val PanelEdge = Color(0xFF262628)
    val Strip = Color(0xFF0A0A0B)       // timeline strip
    val Pill = Color(0xFF2A2A2C)
    val PillHi = Color(0xFF353538)
    val Text = Color(0xFFEDEDED)
    val TextDim = Color(0xFF8C8C90)
    val TextFaint = Color(0xFF55555A)
    val Rec = Color(0xFFE3262E)
    val RecDeep = Color(0xFF3A0B0E)
    val LcdTop = Color(0xFF0B0E10)
    val LcdBottom = Color(0xFF3A4850)
    val Ok = Color(0xFF7BD88F)
    val Warn = Color(0xFFE8B34B)
}

val Plex = FontFamily(
    Font(R.font.plex_mono_regular, FontWeight.Normal),
    Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_semibold, FontWeight.SemiBold),
)

fun mono(size: TextUnit = 13.sp, weight: FontWeight = FontWeight.Medium, color: Color = Ax.Text, spacing: TextUnit = 0.5.sp) =
    TextStyle(fontFamily = Plex, fontSize = size, fontWeight = weight, color = color, letterSpacing = spacing)
