package it.groceryplanner.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import it.groceryplanner.app.data.AppDatabase
import it.groceryplanner.app.data.TextCipher
import it.groceryplanner.cloud.CloudConfig
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** Applicazione vuota: i test costruiscono da soli le dipendenze. */
class TestApplication : Application()

/** Solo per i test: l'Android Keystore non esiste fuori da un telefono. */
class ReversingCipher : TextCipher {
    override fun encrypt(text: String) = "finto:" + text.reversed()
    override fun decrypt(text: String) = if (text.startsWith("finto:")) text.removePrefix("finto:").reversed() else null
}

val MONDAY_MORNING: Clock = Clock.fixed(Instant.parse("2026-12-28T08:00:00Z"), ZoneId.of("Europe/Rome"))

val context: Context get() = ApplicationProvider.getApplicationContext()

fun memoryDatabase(): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

fun container(config: CloudConfig = CloudConfig("", "", ""), database: AppDatabase = memoryDatabase(), clock: Clock = MONDAY_MORNING): AppContainer {
    WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    return AppContainer(context, database, config, ReversingCipher(), clock)
}
