package com.dairyfarm.app.data.local

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun toOutboxStatus(value: String): OutboxStatus = OutboxStatus.valueOf(value)

    @TypeConverter
    fun fromOutboxStatus(value: OutboxStatus): String = value.name

    @TypeConverter
    fun toLocalSyncState(value: String): LocalSyncState = LocalSyncState.valueOf(value)

    @TypeConverter
    fun fromLocalSyncState(value: LocalSyncState): String = value.name

    @TypeConverter
    fun toReceiptUploadState(value: String): ReceiptUploadState = ReceiptUploadState.valueOf(value)

    @TypeConverter
    fun fromReceiptUploadState(value: ReceiptUploadState): String = value.name
}
