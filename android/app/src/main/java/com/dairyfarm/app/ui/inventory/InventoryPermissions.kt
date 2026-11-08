package com.dairyfarm.app.ui.inventory

import com.dairyfarm.app.data.auth.SessionSnapshot

object InventoryPermissions {
    private val KEYS = setOf("inventoryView", "inventoryEdit", "inventoryAdjust")

    private fun keysPresent(session: SessionSnapshot): Boolean =
        session.membership.permissions?.keys?.any { it in KEYS } == true

    fun canView(session: SessionSnapshot): Boolean {
        if (session.membership.role == "OWNER") return true
        val perms = session.membership.permissions
        return if (!keysPresent(session)) {
            true
        } else {
            perms?.get("inventoryView") == true
        }
    }

    fun canEdit(session: SessionSnapshot): Boolean {
        if (session.membership.role == "OWNER") return true
        val perms = session.membership.permissions
        return if (!keysPresent(session)) {
            true
        } else {
            perms?.get("inventoryEdit") == true
        }
    }

    fun canAdjust(session: SessionSnapshot): Boolean {
        if (session.membership.role == "OWNER") return true
        val perms = session.membership.permissions
        return if (!keysPresent(session)) {
            false
        } else {
            perms?.get("inventoryAdjust") == true
        }
    }
}
