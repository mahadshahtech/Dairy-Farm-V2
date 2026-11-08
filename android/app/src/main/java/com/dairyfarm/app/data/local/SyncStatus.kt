package com.dairyfarm.app.data.local

enum class OutboxStatus {
    PENDING,
    IN_FLIGHT,
    NEEDS_ATTENTION,
    DONE,
}

enum class LocalSyncState {
    SAVED_OFFLINE,
    SYNCING,
    SYNCED,
    NEEDS_ATTENTION,
}

/** Receipt binary is tracked separately from expense row sync. */
enum class ReceiptUploadState {
    NONE,
    PENDING,
    UPLOADING,
    UPLOADED,
    FAILED,
}
