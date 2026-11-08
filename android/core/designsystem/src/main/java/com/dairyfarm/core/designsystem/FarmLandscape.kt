package com.dairyfarm.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * Dashboard hero using the bundled farm illustration ([Painter] from app resources).
 * Artwork is 2:1 — [ContentScale.Fit] keeps cow, barn, and landscape visible without crop.
 *
 * Expected resource: `R.drawable.dairy_farm_hero` (WebP in app `drawable-nodpi`).
 */
@Composable
fun FarmLandscapeIllustration(
    painter: Painter,
    modifier: Modifier = Modifier,
    contentDescription: String = "Dairy farm landscape",
) {
    Image(
        painter = painter,
        contentDescription = contentDescription,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2f)
            .clip(DairyFarmShapes.hero),
        // Artwork is exactly 2:1; FillBounds fills the rounded frame without letterboxing.
        contentScale = ContentScale.FillBounds,
        alignment = Alignment.Center,
    )
}

@Composable
fun PremiumHeroCard(
    painter: Painter,
    modifier: Modifier = Modifier,
    contentDescription: String = "Dairy farm landscape",
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DairyFarmShapes.hero,
        color = DairyFarmColors.SoftMint,
        shadowElevation = 2.dp,
        tonalElevation = 0.dp,
    ) {
        FarmLandscapeIllustration(
            painter = painter,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
