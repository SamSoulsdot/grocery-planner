package it.groceryplanner.app

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import it.groceryplanner.app.sync.AccountManager
import it.groceryplanner.app.sync.AccountState
import it.groceryplanner.app.ui.profile.AccountScreen
import it.groceryplanner.app.ui.profile.AccountViewModel
import it.groceryplanner.app.ui.theme.GroceryTheme
import it.groceryplanner.cloud.CloudException
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Schermata Account con un account simulato: nessuna rete. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, qualifiers = "it-w393dp-h852dp-440dpi")
class AccountScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val account = mockk<AccountManager> {
        every { state } returns MutableStateFlow(AccountState.SignedOut)
        coEvery { resetPassword(any()) } returns Unit
        coEvery { syncDocuments() } returns null
    }

    @Test
    fun `password dimenticata dal codice al nuovo accesso`() {
        coEvery { account.changePassword(any(), "111111", any()) } throws CloudException.Rejected("Codice sbagliato o scaduto. Chiedine uno nuovo")
        coEvery { account.changePassword(any(), "123456", any()) } returns Unit
        val viewModel = AccountViewModel(account)
        compose.setContent { GroceryTheme(false) { AccountScreen({}, viewModel) } }

        compose.onNode(hasSetTextAction() and hasText("Email")).performTextInput("prova@example.test")
        compose.onNodeWithText("Ho dimenticato la password").performScrollTo().performClick()
        compose.onNodeWithText("prova@example.test", substring = true).assertExists()

        val confirm = compose.onNodeWithText("Cambia password e accedi")
        confirm.assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText("Codice")).performTextInput("111111")
        compose.onNode(hasSetTextAction() and hasText("Nuova password")).performTextInput("NuovaPassword1")
        confirm.assertIsEnabled().performClick()
        compose.onNodeWithText("scaduto", substring = true).assertExists()
        coVerify(exactly = 0) { account.syncDocuments() }

        compose.onNode(hasSetTextAction() and hasText("111111")).performTextReplacement("123456")
        confirm.performClick()
        compose.onNodeWithText("Password cambiata.").assertExists()
        compose.onNodeWithText("Accedi").assertExists()
        coVerify(exactly = 1) {
            account.changePassword("prova@example.test", "123456", "NuovaPassword1")
            account.syncDocuments()
        }
    }

    @Test
    fun `dal codice si puo tornare all'accesso`() {
        val viewModel = AccountViewModel(account)
        compose.setContent { GroceryTheme(false) { AccountScreen({}, viewModel) } }
        compose.onNode(hasSetTextAction() and hasText("Email")).performTextInput("prova@example.test")
        compose.onNodeWithText("Ho dimenticato la password").performScrollTo().performClick()
        compose.onNodeWithText("Torna all'accesso").performScrollTo().performClick()
        compose.onNodeWithText("Accedi").assertExists()
    }
}
