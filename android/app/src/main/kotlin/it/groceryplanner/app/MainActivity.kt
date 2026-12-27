package it.groceryplanner.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.data.ThemeChoice
import it.groceryplanner.app.ui.GroceryApp
import it.groceryplanner.app.ui.LocalContainer
import it.groceryplanner.app.ui.theme.GroceryTheme

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as GroceryApplication).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val theme by container.preferences.theme.collectAsStateWithLifecycle(ThemeChoice.SYSTEM)
            CompositionLocalProvider(LocalContainer provides container) {
                GroceryTheme(theme) { GroceryApp() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        container.repository.refreshDate()
    }
}
