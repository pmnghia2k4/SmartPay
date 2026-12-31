package com.example.smartpay.notifications

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.example.smartpay.SmartPayApplication
import java.util.concurrent.TimeUnit

class ImportWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result = try {
        val wallet = (applicationContext as SmartPayApplication).accounts.wallet.value
        if (wallet != null && (inputData.getString("owner") ?: wallet.id) == wallet.id)
            wallet.repository.processPendingBlocking()
        Result.success()
    } catch (_: Exception) {
        // The journal survives this worker/process. Retry with backoff, without dropping the rows.
        Result.retry()
    }

    companion object {
        fun schedule(context: Context, owner: String?) = WorkManager.getInstance(context).enqueueUniqueWork(
            "smartpay-notification-import-$owner", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ImportWorker>()
                .setInputData(androidx.work.workDataOf("owner" to owner))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }
}
