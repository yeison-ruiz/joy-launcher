package com.yeison.joylauncher.ui

import androidx.compose.ui.graphics.Color

object JoyColors {
    val Background = Color(0xFF000000)
    val MapBg = Color(0xFF1B1F26)
    val Card = Color(0xF7292B2F)
    val CardSolid = Color(0xFF292B2F)
    val Control = Color(0xFF3C4043)
    val Text = Color(0xFFE8EAED)
    val TextDim = Color(0xFF9AA0A6)
    val TextSoft = Color(0xFFBDC1C6)
    val Track = Color(0xFF5F6368)
    val Accent = Color(0xFF8AB4F8)
    val Blue = Color(0xFF2F7BF5)
    val Divider = Color(0xFF5F6368)
}

/** Mapa oscuro (igual al diseño v3). */
const val DARK_MAP_STYLE = """
[
  {"elementType":"geometry","stylers":[{"color":"#1b1f26"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"#9aa0a6"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"#1b1f26"}]},
  {"featureType":"administrative","elementType":"geometry","stylers":[{"color":"#2a2f38"}]},
  {"featureType":"poi","elementType":"geometry","stylers":[{"color":"#20252d"}]},
  {"featureType":"poi","elementType":"labels.icon","stylers":[{"saturation":-70},{"lightness":-35}]},
  {"featureType":"poi.business","stylers":[{"visibility":"off"}]},
  {"featureType":"poi.park","elementType":"geometry","stylers":[{"color":"#1a2a22"}]},
  {"featureType":"road","elementType":"geometry","stylers":[{"color":"#343a45"}]},
  {"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#1b1f26"}]},
  {"featureType":"road.local","elementType":"geometry","stylers":[{"color":"#2a2f38"}]},
  {"featureType":"road.arterial","elementType":"geometry","stylers":[{"color":"#3a404b"}]},
  {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#5a6272"}]},
  {"featureType":"road","elementType":"labels.text.fill","stylers":[{"color":"#9aa0a6"}]},
  {"featureType":"transit","elementType":"geometry","stylers":[{"color":"#252b34"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"#15202b"}]},
  {"featureType":"water","elementType":"labels.text.fill","stylers":[{"color":"#4a5160"}]}
]
"""
