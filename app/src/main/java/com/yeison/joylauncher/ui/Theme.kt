package com.yeison.joylauncher.ui

import androidx.compose.ui.graphics.Color

object JoyColors {
    val Background = Color(0xFF07090D)
    val Card = Color(0xFF12171F)
    val CardBorder = Color(0xFF1E2631)
    val Rail = Color(0xFF0D1117)
    val Accent = Color(0xFF4FC3F7)
    val AccentSoft = Color(0x334FC3F7)
    val Text = Color(0xFFF2F5F8)
    val TextDim = Color(0xFF8B97A6)
    val Spotify = Color(0xFF1DB954)
    val Waze = Color(0xFF33CCFF)
    val Warning = Color(0xFFFFB74D)
}

/** Estilo oscuro para Google Maps de noche. */
const val NIGHT_MAP_STYLE = """
[
  {"elementType":"geometry","stylers":[{"color":"#1d2330"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"#8a96a8"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"#141922"}]},
  {"featureType":"administrative","elementType":"geometry","stylers":[{"color":"#2b3442"}]},
  {"featureType":"poi","elementType":"geometry","stylers":[{"color":"#222a37"}]},
  {"featureType":"poi","elementType":"labels.icon","stylers":[{"saturation":-60},{"lightness":-30}]},
  {"featureType":"poi.park","elementType":"geometry","stylers":[{"color":"#1b2a26"}]},
  {"featureType":"road","elementType":"geometry","stylers":[{"color":"#2e3747"}]},
  {"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#1a202b"}]},
  {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#3d4a5f"}]},
  {"featureType":"road","elementType":"labels.text.fill","stylers":[{"color":"#9aa7b9"}]},
  {"featureType":"transit","elementType":"geometry","stylers":[{"color":"#263040"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"#0f1622"}]},
  {"featureType":"water","elementType":"labels.text.fill","stylers":[{"color":"#3d4a5f"}]}
]
"""
