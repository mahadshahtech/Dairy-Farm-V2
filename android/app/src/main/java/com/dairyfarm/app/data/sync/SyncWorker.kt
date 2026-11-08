package com.dairyfarm.app.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncEngine: SyncEngine,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val result = syncEngine.syncNow()
        return when {
            result.success -> Result.success()
            result.retry -> Result.retry()
            result.authExpired -> Result.failure()
            else -> Result.retry()
        }
    }
}
