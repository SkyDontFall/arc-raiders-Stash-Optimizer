package com.stashoptimizer.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Chamfered corners: the top-start and bottom-end corners are cut, like stencilled crate plates.
 * Material components get the same language through [StashMaterialShapes].
 */
object StashShapes {
    val Chip = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp)
    val Button = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
    val Panel = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)
    val PanelLarge = CutCornerShape(topStart = 22.dp, bottomEnd = 22.dp)
    val Tile = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp)
    val Cell = RoundedCornerShape(2.dp)
    val Pill = RoundedCornerShape(50)
}

val StashMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp),
    medium = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp),
    large = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp),
    extraLarge = CutCornerShape(topStart = 24.dp, bottomEnd = 24.dp),
)
