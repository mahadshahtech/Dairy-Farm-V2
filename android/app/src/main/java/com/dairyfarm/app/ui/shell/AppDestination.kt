package com.dairyfarm.app.ui.shell

import androidx.compose.ui.graphics.vector.ImageVector
import com.dairyfarm.app.R
import com.dairyfarm.core.designsystem.DairyFarmNavIcons

/**
 * Primary destinations — visual order Milk | Expenses | Home | Cattle | More.
 * Icons: Material Symbols Rounded (same family as metric / shortcut tiles).
 */
enum class AppDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    Milk("milk", R.string.nav_milk, DairyFarmNavIcons.Milk),
    Expenses("expenses", R.string.nav_expenses, DairyFarmNavIcons.Expenses),
    Home("home", R.string.nav_home, DairyFarmNavIcons.Home),
    Cattle("cattle", R.string.nav_cattle, DairyFarmNavIcons.Cattle),
    More("more", R.string.nav_more, DairyFarmNavIcons.More),
}
