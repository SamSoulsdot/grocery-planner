package it.groceryplanner.app

import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import it.groceryplanner.app.sync.AccountManager
import it.groceryplanner.app.sync.SyncWorker
import it.groceryplanner.cloud.CloudException
import java.io.IOException
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Quando riprovare e quando fermarsi. L'account è simulato: qui conta solo la decisione del worker. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class SyncWorkerTest {
    private val account = mockk<AccountManager> {
        coEvery { refreshPublicData() } returns Unit
        coEvery { syncDocuments() } returns null
    }

    private suspend fun run(attempt: Int = 0): Result {
        val app = mockk<GroceryApplication>(relaxed = true)
        every { app.applicationContext } returns app
        every { app.container.account } returns account
        return TestListenableWorkerBuilder<SyncWorker>(app).setRunAttemptCount(attempt).build().doWork()
    }

    @Test
    fun `tutto riuscito`() = runTest {
        assertEquals(Result.success(), run())
    }

    @Test
    fun `un catalogo irraggiungibile non ferma i dati personali`() = runTest {
        coEvery { account.refreshPublicData() } throws CloudException.Unavailable(503)
        assertEquals(Result.retry(), run())
        coVerify(exactly = 1) { account.syncDocuments() }
    }

    @Test
    fun `un errore del disco viene ritentato`() = runTest {
        coEvery { account.syncDocuments() } throws IOException("disco pieno, errore di prova")
        assertEquals(Result.retry(), run())
    }

    @Test
    fun `una sessione scaduta non viene ritentata`() = runTest {
        coEvery { account.syncDocuments() } throws CloudException.SignedOut()
        assertEquals(Result.failure(), run())
    }

    @Test
    fun `dopo cinque tentativi si ferma fino al prossimo turno`() = runTest {
        coEvery { account.syncDocuments() } throws CloudException.Unavailable(503)
        assertEquals(Result.retry(), run(attempt = 4))
        assertEquals(Result.failure(), run(attempt = 5))
    }
}
