package it.groceryplanner.app

import android.app.UiModeManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.groceryplanner.app.data.ThemeChoice
import it.groceryplanner.app.ui.GroceryApp
import it.groceryplanner.app.ui.LocalContainer
import it.groceryplanner.app.ui.theme.GroceryTheme
import it.groceryplanner.app.ui.theme.darkScheme
import it.groceryplanner.app.ui.theme.isDark
import it.groceryplanner.app.ui.theme.lightScheme

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as GroceryApplication).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // Finché la scelta non è letta non si disegna nulla: così non compare per un attimo il tema sbagliato.
            val saved by container.preferences.theme.collectAsStateWithLifecycle(null)
            val theme = saved ?: return@setContent
            val dark = theme.isDark()
            LaunchedEffect(theme, dark) { matchSystem(theme, dark) }
            CompositionLocalProvider(LocalContainer provides container) {
                GroceryTheme(dark) { GroceryApp() }
            }
        }
    }

    /** Il tema dell'app può essere diverso da quello del telefono: icone di sistema, fondo della finestra e avvio lo seguono. */
    private fun matchSystem(theme: ThemeChoice, dark: Boolean) {
        val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        window.setBackgroundDrawable((if (dark) darkScheme else lightScheme).background.toArgb().toDrawable())
        // Da Android 12 il sistema ricorda la scelta e la usa già per la schermata di avvio.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                ThemeChoice.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeChoice.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeChoice.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }

    override fun onResume() {
        super.onResume()
        container.repository.refreshDate()
    }
}
