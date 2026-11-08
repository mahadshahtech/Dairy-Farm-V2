package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Bound identity for this farm-scoped database file. */
@Entity(tableName = "local_session_meta")
data class LocalSessionMetaEntity(
    @PrimaryKey val id: Int = 1,
    val farmId: String,
    val userId: String,
    val membershipId: String,
    val role: String,
    val boundAtMillis: Long,
)
