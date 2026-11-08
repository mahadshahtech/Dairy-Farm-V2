package com.dairyfarm.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class DairyFarmIconKind {
    Milk,
    Sale,
    Revenue,
    Expense,
    Cattle,
    Alert,
    AddMilk,
    AddSale,
    AddExpense,
    AddCattle,
    Customers,
    Calendar,
    Cash,
    History,
    Categories,
    Excel,
    Pdf,
    Analytics,
    Finance,
    Vet,
    Feed,
    Breeding,
    Team,
    Settings,
    SessionMorning,
    SessionAfternoon,
    SessionEvening,
    Home,
    More,
    Sync,
    Reports,
    MonthClosing,
    Invite,
    Security,
}

/** Single coherent Material Symbols Rounded family for the whole app. */
fun dairyFarmIcon(kind: DairyFarmIconKind): ImageVector = when (kind) {
    DairyFarmIconKind.Milk, DairyFarmIconKind.AddMilk, DairyFarmIconKind.SessionAfternoon ->
        Icons.Rounded.LocalDrink
    DairyFarmIconKind.Sale, DairyFarmIconKind.AddSale -> Icons.Rounded.ShoppingCart
    DairyFarmIconKind.Revenue -> Icons.Rounded.TrendingUp
    DairyFarmIconKind.Expense, DairyFarmIconKind.AddExpense -> Icons.Rounded.ReceiptLong
    DairyFarmIconKind.Cattle, DairyFarmIconKind.AddCattle -> Icons.Rounded.Pets
    DairyFarmIconKind.Alert -> Icons.Rounded.Notifications
    DairyFarmIconKind.Customers, DairyFarmIconKind.Team -> Icons.Rounded.People
    DairyFarmIconKind.Calendar -> Icons.Rounded.CalendarMonth
    DairyFarmIconKind.Cash -> Icons.Rounded.Payments
    DairyFarmIconKind.History -> Icons.Rounded.History
    DairyFarmIconKind.Categories -> Icons.Rounded.Category
    DairyFarmIconKind.Excel -> Icons.Rounded.TableChart
    DairyFarmIconKind.Pdf -> Icons.Rounded.Description
    DairyFarmIconKind.Analytics -> Icons.Rounded.Analytics
    DairyFarmIconKind.Finance -> Icons.Rounded.AccountBalanceWallet
    DairyFarmIconKind.Vet -> Icons.Rounded.MedicalServices
    DairyFarmIconKind.Feed -> Icons.Rounded.Grass
    DairyFarmIconKind.Breeding -> Icons.Rounded.Favorite
    DairyFarmIconKind.Settings -> Icons.Rounded.Settings
    DairyFarmIconKind.SessionMorning -> Icons.Rounded.WbSunny
    DairyFarmIconKind.SessionEvening -> Icons.Rounded.NightsStay
    DairyFarmIconKind.Home -> Icons.Rounded.Home
    DairyFarmIconKind.More -> Icons.Rounded.MoreHoriz
    DairyFarmIconKind.Sync -> Icons.Rounded.CloudSync
    DairyFarmIconKind.Reports -> Icons.Rounded.Assessment
    DairyFarmIconKind.MonthClosing -> Icons.Rounded.EventAvailable
    DairyFarmIconKind.Invite -> Icons.Rounded.PersonAdd
    DairyFarmIconKind.Security -> Icons.Rounded.Lock
}

fun dairyFarmIconBackground(kind: DairyFarmIconKind): Color = when (kind) {
    DairyFarmIconKind.Milk, DairyFarmIconKind.AddMilk -> DairyFarmColors.IconMilkBg
    DairyFarmIconKind.Sale, DairyFarmIconKind.AddSale -> DairyFarmColors.IconSaleBg
    DairyFarmIconKind.Revenue -> DairyFarmColors.IconRevenueBg
    DairyFarmIconKind.Expense, DairyFarmIconKind.AddExpense -> DairyFarmColors.IconExpenseBg
    DairyFarmIconKind.Cattle, DairyFarmIconKind.AddCattle -> DairyFarmColors.IconCattleBg
    DairyFarmIconKind.Alert -> DairyFarmColors.IconAlertBg
    DairyFarmIconKind.Customers, DairyFarmIconKind.Team -> Color(0xFFE0E7FF)
    DairyFarmIconKind.Calendar -> Color(0xFFFFEDD5)
    DairyFarmIconKind.Cash, DairyFarmIconKind.Finance -> Color(0xFFD1FAE5)
    DairyFarmIconKind.History, DairyFarmIconKind.Settings, DairyFarmIconKind.More -> Color(0xFFE5E7EB)
    DairyFarmIconKind.Categories -> Color(0xFFF3E8FF)
    DairyFarmIconKind.Excel -> Color(0xFFDCFCE7)
    DairyFarmIconKind.Pdf -> Color(0xFFFFE4E6)
    DairyFarmIconKind.Analytics -> Color(0xFFDBEAFE)
    DairyFarmIconKind.Vet -> Color(0xFFE0E7FF)
    DairyFarmIconKind.Feed -> Color(0xFFFEF3C7)
    DairyFarmIconKind.Breeding -> Color(0xFFFCE7F3)
    DairyFarmIconKind.SessionMorning -> Color(0xFFFFF7ED)
    DairyFarmIconKind.SessionAfternoon -> Color(0xFFE0F2FE)
    DairyFarmIconKind.SessionEvening -> Color(0xFFEDE9FE)
    DairyFarmIconKind.Home -> Color(0xFFDCFCE7)
    DairyFarmIconKind.Sync -> Color(0xFFE0F2FE)
    DairyFarmIconKind.Reports -> Color(0xFFDBEAFE)
    DairyFarmIconKind.MonthClosing -> Color(0xFFFFEDD5)
    DairyFarmIconKind.Invite -> Color(0xFFE0E7FF)
    DairyFarmIconKind.Security -> Color(0xFFFEE2E2)
}

fun dairyFarmIconTint(kind: DairyFarmIconKind): Color = when (kind) {
    DairyFarmIconKind.Milk, DairyFarmIconKind.AddMilk, DairyFarmIconKind.SessionAfternoon ->
        DairyFarmColors.MilkBlue
    DairyFarmIconKind.Sale, DairyFarmIconKind.AddSale -> DairyFarmColors.LeafGreen
    DairyFarmIconKind.Revenue, DairyFarmIconKind.Cash, DairyFarmIconKind.Finance ->
        DairyFarmColors.RevenueGreen
    DairyFarmIconKind.Expense, DairyFarmIconKind.AddExpense, DairyFarmIconKind.Alert ->
        DairyFarmColors.ExpenseCoral
    DairyFarmIconKind.Cattle, DairyFarmIconKind.AddCattle -> DairyFarmColors.CattleAmber
    DairyFarmIconKind.Customers, DairyFarmIconKind.Team -> Color(0xFF4F46E5)
    DairyFarmIconKind.Calendar, DairyFarmIconKind.SessionMorning -> Color(0xFFEA580C)
    DairyFarmIconKind.History, DairyFarmIconKind.Settings, DairyFarmIconKind.More -> Color(0xFF4B5563)
    DairyFarmIconKind.Categories -> Color(0xFF7C3AED)
    DairyFarmIconKind.Excel -> Color(0xFF15803D)
    DairyFarmIconKind.Pdf -> Color(0xFFBE123C)
    DairyFarmIconKind.Analytics -> Color(0xFF2563EB)
    DairyFarmIconKind.Vet -> Color(0xFF6366F1)
    DairyFarmIconKind.Feed -> Color(0xFFD97706)
    DairyFarmIconKind.Breeding -> Color(0xFFDB2777)
    DairyFarmIconKind.SessionEvening -> Color(0xFF7C3AED)
    DairyFarmIconKind.Home -> DairyFarmColors.ForestGreen
    DairyFarmIconKind.Sync -> Color(0xFF0284C7)
    DairyFarmIconKind.Reports -> Color(0xFF2563EB)
    DairyFarmIconKind.MonthClosing -> Color(0xFFEA580C)
    DairyFarmIconKind.Invite -> Color(0xFF4F46E5)
    DairyFarmIconKind.Security -> Color(0xFFB91C1C)
}

/**
 * Soft tinted tile + Material Symbols Rounded glyph.
 * No PNG cutouts or white image backgrounds.
 */
@Composable
fun ColorfulIconTile(
    kind: DairyFarmIconKind,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(DairyFarmShapes.iconTile)
            .background(dairyFarmIconBackground(kind)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = dairyFarmIcon(kind),
            contentDescription = null,
            modifier = Modifier.size(size * 0.52f),
            tint = dairyFarmIconTint(kind),
        )
    }
}

/** Nav destinations — Material Symbols Rounded, same family as [ColorfulIconTile]. */
object DairyFarmNavIcons {
    val Milk: ImageVector get() = Icons.Rounded.WaterDrop
    val Expenses: ImageVector get() = Icons.Rounded.ReceiptLong
    val Home: ImageVector get() = Icons.Rounded.Home
    val Cattle: ImageVector get() = Icons.Rounded.Pets
    val More: ImageVector get() = Icons.Rounded.MoreHoriz
}
