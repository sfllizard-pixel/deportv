package com.deportv.app.work

import android.content.Context
import androidx.work.*
import com.deportv.app.data.Repository
import com.deportv.app.data.Settings
import java.util.concurrent.TimeUnit

/**
 * Actualiza la guía en segundo plano (la Mi Box suele estar siempre enchufada),
 * para que al abrir DeporTV ya esté todo al día sin esperar descargas.
 */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (settings.config == null) return Result.success()
        val repo = Repository(applicationContext, settings)
        if (repo.crestsAreStale()) runCatching { repo.refreshCrests() }
        if (!repo.epgIsStale()) return Result.success()
        return try {
            repo.refresh()
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val NAME = "deportv-refresh"

        /** Programa (o reprograma) la actualización periódica según el ajuste de horas. */
        fun schedule(ctx: Context) {
            val wm = WorkManager.getInstance(ctx)
            val hours = Settings(ctx).autoRefreshHours
            if (hours <= 0) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(hours.toLong(), TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
