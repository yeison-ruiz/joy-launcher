package com.yeison.joylauncher.ui

import androidx.compose.ui.graphics.Color

object JoyColors {
    val Background = Color(0xFF000000)
    val MapBg = Color(0xFF1C2634)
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
  {"elementType":"geometry","stylers":[{"color":"#1c2634"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"#a9b6c6"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"#16202c"},{"weight":3}]},
  {"elementType":"labels.icon","stylers":[{"saturation":-60},{"lightness":-25}]},
  {"featureType":"administrative","elementType":"geometry","stylers":[{"color":"#33435a"}]},
  {"featureType":"administrative.locality","elementType":"labels.text.fill","stylers":[{"color":"#dde4ee"}]},
  {"featureType":"administrative.neighborhood","elementType":"labels.text.fill","stylers":[{"color":"#8ea0b5"}]},
  {"featureType":"landscape.man_made","elementType":"geometry.fill","stylers":[{"color":"#2b3a50"}]},
  {"featureType":"landscape.man_made","elementType":"geometry.stroke","stylers":[{"color":"#3a4c66"}]},
  {"featureType":"landscape.natural","elementType":"geometry","stylers":[{"color":"#1d2937"}]},
  {"featureType":"poi","elementType":"geometry","stylers":[{"color":"#22303f"}]},
  {"featureType":"poi","elementType":"labels.text.fill","stylers":[{"color":"#7f90a4"}]},
  {"featureType":"poi.business","stylers":[{"visibility":"off"}]},
  {"featureType":"poi.park","elementType":"geometry","stylers":[{"color":"#1c3536"}]},
  {"featureType":"poi.park","elementType":"labels.text.fill","stylers":[{"color":"#5f8c80"}]},
  {"featureType":"road","elementType":"geometry.fill","stylers":[{"color":"#38475b"}]},
  {"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#1a2431"}]},
  {"featureType":"road","elementType":"labels.text.fill","stylers":[{"color":"#c3cdda"}]},
  {"featureType":"road.local","elementType":"geometry.fill","stylers":[{"color":"#2f3c4e"}]},
  {"featureType":"road.arterial","elementType":"geometry.fill","stylers":[{"color":"#45566d"}]},
  {"featureType":"road.highway","elementType":"geometry.fill","stylers":[{"color":"#5d7290"}]},
  {"featureType":"road.highway","elementType":"geometry.stroke","stylers":[{"color":"#2a3749"}]},
  {"featureType":"road.highway","elementType":"labels.text.fill","stylers":[{"color":"#e6ecf3"}]},
  {"featureType":"road.highway.controlled_access","elementType":"geometry.fill","stylers":[{"color":"#6b82a2"}]},
  {"featureType":"transit","stylers":[{"visibility":"simplified"}]},
  {"featureType":"transit","elementType":"geometry","stylers":[{"color":"#27344a"}]},
  {"featureType":"transit.station","elementType":"labels.text.fill","stylers":[{"color":"#8197b3"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"#0e1a2a"}]},
  {"featureType":"water","elementType":"labels.text.fill","stylers":[{"color":"#4f6f92"}]}
]
"""
