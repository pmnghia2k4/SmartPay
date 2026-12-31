package com.example.smartpay.cloud

import android.content.Context
import androidx.work.*
import com.example.smartpay.SmartPayApplication
import com.example.smartpay.data.WalletDatabase
import com.example.smartpay.data.WalletSyncStore
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

class WalletSyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val accounts get() = (applicationContext as SmartPayApplication).accounts

    override fun doWork(): Result = synchronized(syncLock) {
        val id = inputData.getString("owner") ?: return@synchronized Result.failure()
        val opened = accounts.wallet.value?.takeIf { it.id == id } ?: return@synchronized Result.success()
        fun current() { if (isStopped || accounts.wallet.value !== opened) throw AccountClosed() }
        fun status(text: String) { if (accounts.wallet.value === opened) accounts.syncStatus.value = text }
        try {
            current()
            status("Đang đồng bộ…")
            var session = accounts.token(id)
            fun <T> request(action: (AccountSession) -> T): T {
                current()
                return try { action(session) } catch (failure: ApiFailure) {
                    if (failure.status != 401) throw failure
                    session = accounts.token(id, session.access)
                    current()
                    action(session)
                }
            }
            if (!request(SupabaseApi::isActive)) {
                accounts.locked(opened)
                return@synchronized Result.success()
            }
            WalletDatabase(applicationContext, opened.databaseName).use { helper ->
                val store = WalletSyncStore(helper)
                for (kind in listOf(WalletSyncStore.TRANSACTIONS, WalletSyncStore.BUDGETS, WalletSyncStore.BALANCES)) {
                    while (true) {
                        current()
                        val rows = store.pending(kind, id)
                        if (rows.length() == 0) break
                        request { SupabaseApi.push(kind, rows, it) }
                        current()
                        store.acknowledge(kind, rows)
                    }
                    var cursor: String? = null
                    do {
                        val rows = request { SupabaseApi.page(kind, cursor, it) }
                        current()
                        store.receive(kind, rows, id)
                        cursor = if (rows.length() == 100) rows.getJSONObject(99).getString("record_key") else null
                    } while (cursor != null)
                }
            }
            current()
            opened.repository.afterSync()
            status("Đã đồng bộ lúc " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()))
            Result.success()
        } catch (_: AccountClosed) { Result.success() }
        catch (failure: Exception) {
            // A failed first download is not evidence that this account has no opening balance.
            if (accounts.wallet.value === opened) opened.repository.refresh()
            val missing = failure is ApiFailure && (failure.status == 404 || failure.code in listOf("PGRST205","42501"))
            status(if (missing) "Chưa truy cập được bảng SmartPay. Kiểm tra cấu hình Supabase."
                else "Chưa đồng bộ được. Dữ liệu đã lưu trên máy.")
            Result.retry()
        }
    }

    companion object {
        private val syncLock = Any()
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun enqueue(context: Context, id: String, retryNow: Boolean = false) {
            val work = OneTimeWorkRequestBuilder<WalletSyncWorker>().setInputData(workDataOf("owner" to id))
                .setConstraints(network).addTag("wallet-sync-$id").build()
            val policy = if (retryNow) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork("wallet-now-$id", policy, work)
        }
        fun periodic(context: Context, id: String) {
            val work = PeriodicWorkRequestBuilder<WalletSyncWorker>(15, TimeUnit.MINUTES)
                .setInputData(workDataOf("owner" to id)).setConstraints(network).addTag("wallet-sync-$id").build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("wallet-periodic-$id", ExistingPeriodicWorkPolicy.KEEP, work)
        }
        fun cancel(context: Context, id: String) { WorkManager.getInstance(context).cancelAllWorkByTag("wallet-sync-$id") }
    }
}
