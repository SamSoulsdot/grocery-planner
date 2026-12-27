package it.groceryplanner.app.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.R
import it.groceryplanner.app.sync.AccountManager
import it.groceryplanner.app.sync.AccountState
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.ListRow
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.components.Notice
import it.groceryplanner.app.ui.components.NoticeTone
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.Shelf
import it.groceryplanner.cloud.CloudException
import it.groceryplanner.cloud.SignUpResult
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AccountUi(val busy: Boolean = false, val error: String? = null, val info: String? = null)

class AccountViewModel(private val account: AccountManager) : ViewModel() {
    val state: StateFlow<AccountState?> = account.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val status = MutableStateFlow(AccountUi())
    val ui: StateFlow<AccountUi> = status.asStateFlow()

    /** Indirizzo a cui è stato inviato il codice per cambiare la password. */
    private val recovering = MutableStateFlow<String?>(null)
    val recoveringEmail: StateFlow<String?> = recovering.asStateFlow()

    fun signIn(email: String, password: String) = perform {
        account.signIn(email, password)
        account.syncDocuments()
        null
    }

    fun signUp(email: String, password: String) = perform {
        when (account.signUp(email, password)) {
            SignUpResult.ConfirmEmail -> "Ti abbiamo inviato un'email: apri il link per confermare l'indirizzo, poi torna qui e accedi. Se dopo il link vedi una pagina vuota, va bene lo stesso."
            is SignUpResult.SignedIn -> {
                account.syncDocuments()
                "Account creato. I dati di questo telefono sono salvati anche online."
            }
        }
    }

    fun resetPassword(email: String) = perform {
        account.resetPassword(email)
        recovering.value = email.trim()
        "Se l'indirizzo è registrato, riceverai un'email con un codice."
    }

    fun changePassword(code: String, password: String) = perform {
        account.changePassword(checkNotNull(recovering.value), code, password)
        recovering.value = null
        account.syncDocuments()
        "Password cambiata."
    }

    fun cancelRecovery() {
        recovering.value = null
        status.value = AccountUi()
    }

    fun sync() = perform {
        account.refreshPublicData()
        account.syncDocuments()
        "Tutto sincronizzato."
    }

    fun useThisAccount() = perform {
        account.useThisAccount()
        "Ora vedi i dati di questo account."
    }

    fun signOut(deleteLocalData: Boolean) = perform {
        account.signOut(deleteLocalData)
        null
    }

    fun deleteAccount() = perform {
        account.deleteAccount()
        "Account e dati online eliminati. I dati su questo telefono sono rimasti."
    }

    fun export(write: (String) -> Unit) = perform {
        val data = account.exportData()
        withContext(Dispatchers.IO) { write(data) }
        "Dati esportati."
    }

    private fun perform(action: suspend () -> String?) {
        if (status.value.busy) return
        status.value = AccountUi(busy = true)
        viewModelScope.launch {
            status.value = try {
                AccountUi(info = action())
            } catch (error: CloudException) {
                AccountUi(error = error.message)
            } catch (_: IOException) {
                AccountUi(error = "File non salvato. Controlla lo spazio disponibile e riprova")
            }
        }
    }
}

@Composable
fun AccountScreen(onBack: () -> Unit, viewModel: AccountViewModel = appViewModel { AccountViewModel(it.account) }) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val recovering by viewModel.recoveringEmail.collectAsStateWithLifecycle()
    Screen("Account", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding), Arrangement.spacedBy(12.dp)) {
            if (ui.busy) Waiting()
            ui.error?.let { Notice(it, tone = NoticeTone.PROBLEM) }
            ui.info?.let { Notice(it) }
            when (val current = state) {
                null -> Loading()
                AccountState.NotConfigured -> Text(
                    "Questa versione dell'app non è collegata a un server. Piano, lista e preferenze restano su questo telefono e funzionano senza connessione.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                AccountState.SignedOut -> recovering?.let { NewPassword(viewModel, it, ui.busy) } ?: SignIn(viewModel, ui.busy)
                is AccountState.SignedIn -> SignedIn(viewModel, current, ui.busy)
            }
        }
    }
}

@Composable
private fun SignIn(viewModel: AccountViewModel, busy: Boolean) {
    var email by rememberSaveable { mutableStateOf("") }
    val secret = rememberTextFieldState()
    val password = secret.text.toString()
    val ready = !busy && '@' in email && password.length >= 8
    Text("Con un account ritrovi piano, lista e preferenze su più telefoni. I dati viaggiano su una connessione cifrata e gli altri utenti non possono vederli.", style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        email, { email = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }, label = { Text("Email") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    OutlinedSecureTextField(
        secret, Modifier.fillMaxWidth().semantics { contentType = ContentType.Password }, label = { Text("Password") },
        supportingText = { Text("Almeno 8 caratteri") },
    )
    Button({ viewModel.signIn(email, password) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Accedi") }
    OutlinedButton({ viewModel.signUp(email, password) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Crea un account") }
    TextButton({ viewModel.resetPassword(email) }, enabled = !busy && '@' in email) { Text("Ho dimenticato la password") }
}

/** Il server gratuito si ferma quando non serve: dopo qualche secondo spiega perché si aspetta. */
@Composable
private fun Waiting() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(6_000)
        slow = true
    }
    LinearProgressIndicator(Modifier.fillMaxWidth())
    if (slow) Text("Il server si sta avviando: può volerci un minuto.", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun NewPassword(viewModel: AccountViewModel, email: String, busy: Boolean) {
    var code by rememberSaveable { mutableStateOf("") }
    val secret = rememberTextFieldState()
    val password = secret.text.toString()
    Text("Scrivi il codice inviato a $email e scegli una nuova password.", style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        code, { code = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode }, label = { Text("Codice") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    OutlinedSecureTextField(
        secret, Modifier.fillMaxWidth().semantics { contentType = ContentType.NewPassword }, label = { Text("Nuova password") },
        supportingText = { Text("Almeno 8 caratteri") },
    )
    Button(
        { viewModel.changePassword(code, password) }, Modifier.fillMaxWidth(),
        enabled = !busy && code.count(Char::isDigit) >= 6 && password.length >= 8,
    ) { Text("Cambia password e accedi") }
    TextButton(viewModel::cancelRecovery, enabled = !busy) { Text("Torna all'accesso") }
}

@Composable
private fun SignedIn(viewModel: AccountViewModel, state: AccountState.SignedIn, busy: Boolean) {
    var signingOut by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { target: Uri? ->
        if (target != null) viewModel.export { text ->
            context.contentResolver.openOutputStream(target)?.use { it.write(text.encodeToByteArray()) } ?: throw IOException("Destinazione non disponibile")
        }
    }
    Text(state.email, style = MaterialTheme.typography.titleLarge)
    if (state.otherOwner) {
        Notice(
            "Su questo telefono ci sono dati di un altro account. Non li mescolo: puoi sostituirli con quelli di ${state.email} oppure uscire.",
            title = "Sincronizzazione ferma", tone = NoticeTone.WARNING, action = "Sostituisci i dati", onAction = viewModel::useThisAccount,
        )
    } else {
        Text(
            when {
                state.lastError != null -> state.lastError
                state.pending > 0 -> "Ci sono modifiche da inviare: partono da sole appena c'è connessione."
                state.lastSync != null -> "Ultima sincronizzazione: ${moment(state.lastSync)}."
                else -> "Non ancora sincronizzato."
            },
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    Shelf {
        if (!state.otherOwner) ListRow("Sincronizza ora", icon = R.drawable.ic_sync, onClick = viewModel::sync)
        ListRow("Esporta i miei dati", detail = "Un file con tutto quello che è salvato online", icon = R.drawable.ic_share, onClick = { export.launch("grocery-planner.json") })
        ListRow("Esci", icon = R.drawable.ic_close, onClick = { signingOut = true })
        ListRow("Elimina l'account", detail = "Cancella per sempre i dati online", icon = R.drawable.ic_delete, onClick = { deleting = true })
    }
    if (signingOut) AlertDialog(
        { signingOut = false }, title = { Text("Uscire dall'account?") },
        text = { Text(if (state.pending > 0) "Alcune modifiche non sono ancora online. Se cancelli i dati dal telefono andranno perse." else "Puoi tenere piano e preferenze su questo telefono oppure cancellarli.") },
        confirmButton = {
            TextButton({
                signingOut = false
                viewModel.signOut(false)
            }, enabled = !busy) { Text("Esci e tieni i dati") }
        },
        dismissButton = {
            TextButton({
                signingOut = false
                viewModel.signOut(true)
            }, enabled = !busy) { Text("Esci e cancella") }
        },
    )
    if (deleting) AlertDialog(
        { deleting = false }, title = { Text("Eliminare l'account?") }, text = { Text("I dati online vengono cancellati per sempre. Quelli su questo telefono restano.") },
        confirmButton = {
            TextButton({
                deleting = false
                viewModel.deleteAccount()
            }, enabled = !busy) { Text("Elimina l'account") }
        },
        dismissButton = { TextButton({ deleting = false }) { Text("Annulla") } },
    )
}

private fun moment(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale.ITALY))
