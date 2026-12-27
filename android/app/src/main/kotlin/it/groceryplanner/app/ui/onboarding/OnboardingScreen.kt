package it.groceryplanner.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.LocalContainer
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.app.ui.appViewModel
import it.groceryplanner.app.ui.components.Button
import it.groceryplanner.app.ui.components.Choices
import it.groceryplanner.app.ui.components.FoodFields
import it.groceryplanner.app.ui.components.HouseholdFields
import it.groceryplanner.app.ui.components.MARGIN
import it.groceryplanner.app.ui.components.MoneyFields
import it.groceryplanner.app.ui.components.Muted
import it.groceryplanner.app.ui.components.OutlinedButton
import it.groceryplanner.app.ui.components.Screen
import it.groceryplanner.app.ui.components.TasteFields
import it.groceryplanner.app.ui.components.TextButton
import it.groceryplanner.app.ui.components.TileBand
import it.groceryplanner.app.ui.components.outdent
import it.groceryplanner.app.ui.profile.AccountScreen
import it.groceryplanner.core.UserData
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.Pantry
import it.groceryplanner.core.model.PantryItem
import it.groceryplanner.core.model.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class OnboardingDraft(val profile: Profile = Profile(), val basics: Set<String> = emptySet(), val saving: Boolean = false)

class OnboardingViewModel(repository: GroceryRepository) : WorkspaceViewModel(repository) {
    private val state = MutableStateFlow(OnboardingDraft())
    val draft: StateFlow<OnboardingDraft> = state.asStateFlow()

    fun profile(profile: Profile) {
        state.value = state.value.copy(profile = profile)
    }

    fun toggleBasic(id: String) {
        val basics = state.value.basics
        state.value = state.value.copy(basics = if (id in basics) basics - id else basics + id)
    }

    /** Salva il profilo e prepara subito il primo piano, così la Home non è mai vuota. */
    fun finish() {
        if (state.value.saving) return
        state.value = state.value.copy(saving = true)
        val (profile, basics) = state.value
        viewModelScope.launch {
            repository.edit { space ->
                val user = UserData(profile, Pantry(Pantry.BASICS.filter { it in basics }.map { PantryItem(it) }))
                Workspace(space.catalog, user, space.records, space.today).newPlan(space.today).user
            }
        }
    }
}

private val TITLES = listOf("Chi mangia e quando", "Quanto e dove", "Che cosa vi piace", "Che cosa evitate", "Che cosa avete già")

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = appViewModel { OnboardingViewModel(it.repository) }) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var signingIn by rememberSaveable { mutableStateOf(false) }
    if (signingIn) {
        BackHandler { signingIn = false }
        AccountScreen(onBack = { signingIn = false })
        return
    }
    BackHandler(step > 0) { step-- }
    val catalog = workspace?.catalog ?: return
    val problems = draft.profile.problems()
    Screen(
        TITLES[step], onBack = if (step > 0) ({ step-- }) else null,
        bottom = {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = MARGIN, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
                if (step < TITLES.lastIndex) {
                    Button({ step++ }, Modifier.weight(1f), enabled = step != 1 || problems.isEmpty()) { Text("Continua") }
                } else {
                    OutlinedButton({ step-- }) { Text("Indietro") }
                    Button(viewModel::finish, Modifier.weight(1f), enabled = !draft.saving && problems.isEmpty()) {
                        Text(if (draft.saving) "Preparo il piano" else "Prepara la settimana")
                    }
                }
            }
        },
    ) { padding ->
        AnimatedContent(step, label = "passo") { current ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
                if (current == 0) TileBand(Modifier.outdent(MARGIN).padding(bottom = 12.dp), rows = 2)
                Muted("Passo ${current + 1} di ${TITLES.size}")
                when (current) {
                    0 -> {
                        HouseholdFields(draft.profile, viewModel::profile)
                        if (LocalContainer.current.account.enabled) TextButton({ signingIn = true }, Modifier.padding(top = 16.dp)) { Text("Ho già un account") }
                    }
                    1 -> {
                        MoneyFields(draft.profile, viewModel::profile)
                        problems.firstOrNull()?.let { Text(it, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error) }
                    }
                    2 -> TasteFields(draft.profile, catalog, viewModel::profile)
                    3 -> FoodFields(draft.profile, catalog, viewModel::profile)
                    else -> {
                        Text(
                            "Segna i prodotti base che hai in casa: non finiranno nella lista. Gli altri si aggiungono dopo, dal profilo.",
                            Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge,
                        )
                        Choices(Pantry.BASICS, { it in draft.basics }, { catalog.ingredient(it).name }, viewModel::toggleBasic, multiple = true)
                    }
                }
            }
        }
    }
}
