package com.dairyfarm.app.ui.inventory

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun InventoryNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = "inv_hub",
    onExit: (() -> Unit)? = null,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val atRoot = entry?.destination?.route == startDestination

    fun goBack() {
        if (!nav.popBackStack()) {
            onExit?.invoke()
        }
    }

    BackHandler(enabled = !atRoot || onExit != null) {
        goBack()
    }

    NavHost(navController = nav, startDestination = startDestination, modifier = modifier) {
        composable("inv_hub") {
            InventoryHubScreen(
                onItems = { nav.navigate("inv_items") },
                onReceive = { nav.navigate("inv_receive") },
                onAdjust = { nav.navigate("inv_adjust") },
                onCategories = { nav.navigate("inv_categories") },
            )
        }
        composable("inv_items") {
            InventoryItemsScreen(
                onBack = ::goBack,
                onAdd = { nav.navigate("inv_item_form") },
                onOpen = { id -> nav.navigate("inv_item_detail/$id") },
            )
        }
        composable("inv_item_form") {
            InventoryItemFormScreen(
                itemId = null,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            "inv_item_form/{itemId}",
            arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
        ) { backStack ->
            InventoryItemFormScreen(
                itemId = backStack.arguments?.getString("itemId"),
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            "inv_item_detail/{itemId}",
            arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
        ) { backStack ->
            val id = backStack.arguments?.getString("itemId")!!
            InventoryItemDetailScreen(
                itemId = id,
                onBack = ::goBack,
                onEdit = { nav.navigate("inv_item_form/$id") },
                onReceive = { nav.navigate("inv_receive?itemId=$id") },
            )
        }
        composable(
            "inv_receive?itemId={itemId}",
            arguments = listOf(
                navArgument("itemId") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStack ->
            InventoryReceiveScreen(
                presetItemId = backStack.arguments?.getString("itemId").orEmpty(),
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable("inv_receive") {
            InventoryReceiveScreen(
                presetItemId = "",
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable("inv_adjust") {
            InventoryAdjustScreen(onBack = ::goBack, onSaved = ::goBack)
        }
        composable("inv_categories") {
            InventoryCategoriesScreen(onBack = ::goBack)
        }
    }
}
