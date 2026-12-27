package it.groceryplanner.app.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import it.groceryplanner.app.GroceryApplication
import it.groceryplanner.cloud.CloudException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Aggiorna i dati pubblici e sincronizza quelli personali. Gli errori temporanei vengono ritentati. */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val account = (applicationContext as GroceryApplication).container.account
        // I due passaggi sono indipendenti: un catalogo irraggiungibile non ferma i dati personali.
        val outcomes = listOf(attempt("dati pubblici") { account.refreshPublicData() }, attempt("documenti") { account.syncDocuments() })
        return when {
            outcomes.any { it == Outcome.RETRY } && runAttemptCount < MAX_ATTEMPTS -> Result.retry()
            outcomes.all { it == Outcome.DONE } -> Result.success()
            else -> Result.failure()
        }
    }

    private enum class Outcome { DONE, RETRY, FAILED }

    private suspend fun attempt(name: String, block: suspend () -> Unit): Outcome = try {
        block()
        Outcome.DONE
    } catch (error: CloudException) {
        Log.w(TAG, "Sincronizzazione non riuscita ($name): ${error.javaClass.simpleName}")
        if (error.temporary) Outcome.RETRY else Outcome.FAILED
    } catch (error: IOException) {
        Log.w(TAG, "Salvataggio non riuscito ($name)", error)
        Outcome.RETRY
    }

    private companion object {
        const val TAG = "SyncWorker"
        const val MAX_ATTEMPTS = 5
    }
}

class SyncScheduler(private val context: Context) {
    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(12, TimeUnit.HOURS)
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Dopo una modifica: attende qualche secondo per raccogliere le modifiche successive. */
    fun requestSoon() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(connected)
            .setInitialDelay(5, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE, request)
    }
}
