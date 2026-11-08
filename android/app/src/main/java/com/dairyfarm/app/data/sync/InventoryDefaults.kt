package com.dairyfarm.app.data.sync

data class InventoryCategoryDef(val slug: String, val name: String)

object InventoryDefaults {
    val CATEGORIES = listOf(
        InventoryCategoryDef("feed", "Feed"),
        InventoryCategoryDef("medication", "Medication"),
        InventoryCategoryDef("supplements", "Supplements"),
        InventoryCategoryDef("supplies", "Supplies"),
        InventoryCategoryDef("other", "Other"),
    )
}
