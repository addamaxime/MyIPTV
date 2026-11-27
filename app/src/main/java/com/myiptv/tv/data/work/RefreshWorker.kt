package com.myiptv.tv.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.myiptv.tv.data.importer.RefreshManager
import com.myiptv.tv.data.repository.AccountRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Rafraîchissement quotidien de la playlist du compte actif (les préférences sont réappliquées). */
@HiltWorker
class RefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val refreshManager: RefreshManager,
    private val accounts: AccountRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val account = accounts.getActive() ?: return Result.success()
        // Si l'appli vient déjà de rafraîchir (moins de 6 h), inutile de recommencer.
        if (System.currentTimeMillis() - account.lastRefreshAt < MIN_INTERVAL_MS) return Result.success()
        return when {
            refreshManager.run(account.id) -> Result.success()
            runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }

    private companion object {
        const val MIN_INTERVAL_MS = 6L * 60 * 60 * 1000
    }
}

@Singleton
class RefreshScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    fun scheduleDaily() {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private companion object {
        const val WORK_NAME = "daily_playlist_refresh"
    }
}
