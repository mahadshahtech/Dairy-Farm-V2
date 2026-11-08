package com.dairyfarm.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Reference geometry: cards 16–20dp, icon tiles 12–14dp, stadium buttons. */
object DairyFarmRadius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val tile = 14.dp
    val pill = 50.dp
}

object DairyFarmShapes {
    val button = RoundedCornerShape(DairyFarmRadius.pill)
    val card = RoundedCornerShape(DairyFarmRadius.xl)
    val cardSm = RoundedCornerShape(DairyFarmRadius.lg)
    val sheet = RoundedCornerShape(topStart = DairyFarmRadius.xl, topEnd = DairyFarmRadius.xl)
    val chip = RoundedCornerShape(DairyFarmRadius.pill)
    val field = RoundedCornerShape(DairyFarmRadius.md)
    val iconTile = RoundedCornerShape(DairyFarmRadius.tile)
    val hero = RoundedCornerShape(DairyFarmRadius.xl)
}
