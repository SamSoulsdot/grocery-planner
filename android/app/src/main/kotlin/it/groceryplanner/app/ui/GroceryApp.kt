package it.groceryplanner.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.components.Glyph
import it.groceryplanner.app.ui.components.Loading
import it.groceryplanner.app.ui.home.HomeScreen
import it.groceryplanner.app.ui.list.ListScreen
import it.groceryplanner.app.ui.onboarding.OnboardingScreen
import it.groceryplanner.app.ui.plan.PlanScreen
import it.groceryplanner.app.ui.plan.RecipeScreen
import it.groceryplanner.app.ui.plan.SwapScreen
import it.groceryplanner.app.ui.profile.AccountScreen
import it.groceryplanner.app.ui.profile.EditProfileScreen
import it.groceryplanner.app.ui.profile.PantryScreen
import it.groceryplanner.app.ui.profile.PricesScreen
import it.groceryplanner.app.ui.profile.ProfileScreen
import it.groceryplanner.app.ui.profile.SourcesScreen
import it.groceryplanner.app.ui.stores.StoresScreen
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Slot
import kotlin.reflect.KClass
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object PlanRoute
@Serializable data object ListRoute
@Serializable data object StoresRoute
@Serializable data object ProfileRoute
@Serializable data object EditProfileRoute
@Serializable data object PantryRoute
@Serializable data object PricesRoute
@Serializable data object AccountRoute
@Serializable data object SourcesRoute

@Serializable
data class SwapRoute(val day: Int, val meal: Int) {
    constructor(slot: Slot) : this(slot.day, slot.type.ordinal)

    val slot: Slot get() = Slot(day, MealType.entries[meal])
}

/** [day] negativo: ricetta aperta fuori dal piano, per esempio mentre si sceglie una sostituzione. */
@Serializable
data class RecipeRoute(val id: String, val servings: Int, val day: Int = -1, val meal: Int = 0) {
    constructor(id: String, servings: Int, slot: Slot) : this(id, servings, slot.day, slot.type.ordinal)

    val slot: Slot? get() = if (day < 0) null else Slot(day, MealType.entries[meal])
}

private enum class Tab(val route: Any, val type: KClass<*>, val label: String, @DrawableRes val icon: Int) {
    HOME(HomeRoute, HomeRoute::class, "Home", R.drawable.ic_home),
    PLAN(PlanRoute, PlanRoute::class, "Piano", R.drawable.ic_calendar_month),
    LIST(ListRoute, ListRoute::class, "Lista", R.drawable.ic_shopping_cart),
    STORES(StoresRoute, StoresRoute::class, "Supermercati", R.drawable.ic_storefront),
    PROFILE(ProfileRoute, ProfileRoute::class, "Profilo", R.drawable.ic_person),
}

@Composable
fun GroceryApp() {
    val container = LocalContainer.current
    val workspace by container.repository.workspace.collectAsStateWithLifecycle(null)
    val snackbar = remember { SnackbarHostState() }
    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        when (workspace?.user?.profile) {
            null -> if (workspace == null) Loading() else OnboardingScreen()
            else -> Main(snackbar)
        }
    }
}

@Composable
private fun Main(snackbar: SnackbarHostState) {
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    Scaffold(
        bottomBar = { Tabs(navigation, entry?.destination) },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
    ) { padding ->
        val back: () -> Unit = { navigation.popBackStack() }
        NavHost(navigation, HomeRoute, Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable<HomeRoute> {
                HomeScreen(openPlan = { navigation.openTab(PlanRoute) }, openList = { navigation.openTab(ListRoute) }, openRecipe = { navigation.navigate(it) })
            }
            composable<PlanRoute> { PlanScreen(openRecipe = { navigation.navigate(it) }, openSwap = { navigation.navigate(SwapRoute(it)) }) }
            composable<ListRoute> { ListScreen(openPlan = { navigation.openTab(PlanRoute) }) }
            composable<StoresRoute> { StoresScreen(openProfile = { navigation.navigate(EditProfileRoute) }, openSources = { navigation.navigate(SourcesRoute) }) }
            composable<ProfileRoute> { ProfileScreen(open = { navigation.navigate(it) }) }
            composable<SwapRoute> { SwapScreen(it.toRoute<SwapRoute>().slot, back, { navigation.navigate(it) }) }
            composable<RecipeRoute> { RecipeScreen(it.toRoute(), back) }
            composable<EditProfileRoute> { EditProfileScreen(back) }
            composable<PantryRoute> { PantryScreen(back) }
            composable<PricesRoute> { PricesScreen(back) }
            composable<AccountRoute> { AccountScreen(back) }
            composable<SourcesRoute> { SourcesScreen(back) }
        }
    }
}

private fun NavController.openTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Larghezza di "Supermercati" con i caratteri di dimensione normale. */
private val LONGEST_TAB = 72.dp

@Composable
private fun Tabs(navigation: NavController, destination: NavDestination?) {
    // Nelle schermate di dettaglio la barra lascia spazio al contenuto.
    if (destination != null && Tab.entries.none { destination.hasRoute(it.type) }) return
    val density = LocalDensity.current
    val tabWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } / Tab.entries.size
    // Le etichette crescono con i caratteri di sistema finché "Supermercati" sta nella sua colonna.
    val labels = Density(density.density, density.fontScale.coerceAtMost((tabWidth / LONGEST_TAB).coerceAtLeast(1f)))
    NavigationBar {
        for (tab in Tab.entries) NavigationBarItem(
            selected = destination?.hasRoute(tab.type) == true,
            onClick = { navigation.openTab(tab.route) },
            icon = { Glyph(tab.icon, null) },
            label = {
                CompositionLocalProvider(LocalDensity provides labels) {
                    Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                }
            },
        )
    }
}
