package it.groceryplanner.app

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import it.groceryplanner.app.ui.theme.Tones
import it.groceryplanner.app.ui.theme.darkScheme
import it.groceryplanner.app.ui.theme.darkTones
import it.groceryplanner.app.ui.theme.lightScheme
import it.groceryplanner.app.ui.theme.lightTones
import kotlin.test.Test
import kotlin.test.assertEquals

/** Contrasti secondo le WCAG: 4,5 a 1 per il testo, 3 a 1 per icone, contorni e barre. */
class ThemeTest {
    @Test
    fun `nel tema chiaro tutto si legge`() = assertEquals(emptyList(), weak(lightScheme, lightTones))

    @Test
    fun `nel tema scuro tutto si legge`() = assertEquals(emptyList(), weak(darkScheme, darkTones))

    private fun weak(scheme: ColorScheme, tones: Tones): List<String> {
        val surfaces = mapOf("fondo" to scheme.background, "pannello" to scheme.surfaceContainerLowest, "finestra" to scheme.surfaceContainerHigh)
        val texts = mapOf(
            "testo" to scheme.onSurface, "testo secondario" to scheme.onSurfaceVariant, "titolo" to tones.heading, "principale" to scheme.primary,
            "errore" to scheme.error, "rame" to tones.copperInk, "salvia" to tones.sage,
        )
        val marks = mapOf("contorno" to tones.control, "filo di rame" to tones.copper)
        return buildList {
            for ((place, back) in surfaces) {
                for ((name, ink) in texts) check("$name su $place", ink, back, 4.5)
                for ((name, ink) in marks) check("$name su $place", ink, back, 3.0)
            }
            check("pulsante", scheme.onPrimary, scheme.primary, 4.5)
            check("pulsante d'errore", scheme.onError, scheme.error, 4.5)
            check("avviso", scheme.onSecondaryContainer, scheme.secondaryContainer, 4.5)
            check("attenzione", scheme.onTertiaryContainer, scheme.tertiaryContainer, 4.5)
            check("problema", scheme.onErrorContainer, scheme.errorContainer, 4.5)
            check("messaggio", scheme.inverseOnSurface, scheme.inverseSurface, 4.5)
            check("azione del messaggio", scheme.inversePrimary, scheme.inverseSurface, 4.5)
            check("prezzo verificato", tones.onSageWash, tones.sageWash, 4.5)
            check("etichetta di rame", tones.copperInk, tones.copperWash, 4.5)
            check("importo sul pannello", tones.onPanel, tones.panel, 4.5)
            check("testo sul pannello", tones.onPanelSoft, tones.panel, 4.5)
            check("oltre il budget sul pannello", tones.panelOver, tones.panel, 4.5)
            check("barra sul pannello", tones.panelBar, tones.panelTrack, 3.0)
            check("spunta", scheme.surfaceContainerLowest, tones.sage, 3.0)
            check("barra", tones.sage, scheme.surfaceVariant, 3.0)
        }
    }

    private fun MutableList<String>.check(name: String, ink: Color, back: Color, least: Double) {
        val (light, dark) = listOf(ink.luminance(), back.luminance()).sortedDescending()
        val ratio = (light + 0.05) / (dark + 0.05)
        if (ratio < least) add("$name: %.2f".format(ratio))
    }
}
