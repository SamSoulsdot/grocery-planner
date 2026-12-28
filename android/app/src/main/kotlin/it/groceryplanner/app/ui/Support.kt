package it.groceryplanner.app.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import it.groceryplanner.app.AppContainer
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.core.UserData
import it.groceryplanner.core.Workspace
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer non fornito") }
val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("SnackbarHostState non fornito") }

@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = LocalContainer.current
    return viewModel(key = key) { create(container) }
}

/** Base delle schermate: dati correnti, modifiche e messaggi brevi. */
abstract class WorkspaceViewModel(protected val repository: GroceryRepository) : ViewModel() {
    val workspace: StateFlow<Workspace?> = repository.workspace.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val channel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = channel.receiveAsFlow()

    protected fun say(message: String) {
        channel.trySend(message)
    }

    protected fun edit(message: String? = null, change: (Workspace) -> UserData) {
        viewModelScope.launch {
            repository.edit(change)
            message?.let(::say)
        }
    }
}

@Composable
fun ShowMessages(messages: Flow<String>) {
    val snackbar = LocalSnackbar.current
    LaunchedEffect(messages) { messages.collect { snackbar.showSnackbar(it) } }
}

object Dates {
    private val dayLong = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALY)
    private val weekday = DateTimeFormatter.ofPattern("EEEE", Locale.ITALY)
    private val short = DateTimeFormatter.ofPattern("EEE", Locale.ITALY)
    private val dayShort = DateTimeFormatter.ofPattern("d MMM", Locale.ITALY)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.ITALY)
    private val full = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALY)

    /** "Lunedì 28 dicembre", oppure "Oggi" e "Domani". */
    fun day(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Oggi"
        today.plusDays(1) -> "Domani"
        else -> date.format(dayLong).capitalised()
    }

    /** "Oggi", "Domani" o "Mercoledì": basta dentro la stessa settimana. */
    fun weekday(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Oggi"
        today.plusDays(1) -> "Domani"
        else -> date.format(weekday).capitalised()
    }

    fun shortDay(date: LocalDate): String = date.format(short).capitalised()
    fun long(date: LocalDate): String = date.format(dayLong).capitalised()
    fun dayMonth(date: LocalDate): String = date.format(dayMonth)
    fun range(from: LocalDate, to: LocalDate): String = if (from == to) from.format(dayShort) else "${from.format(dayShort)} – ${to.format(dayShort)}"
    fun full(date: LocalDate): String = date.format(full)
}

fun String.capitalised(): String = replaceFirstChar { it.titlecase(Locale.ITALY) }

/** "1 pasto", "3 pasti". */
fun count(number: Int, one: String, many: String): String = "$number ${if (number == 1) one else many}"
