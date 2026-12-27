package it.groceryplanner.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.ui.theme.LocalGlaze
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.TextButton as MaterialTextButton

/** Pulsanti dell'app: stessa forma dei campi, non la pillola predefinita di Material. */
@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) = MaterialButton(
    onClick, modifier.heightIn(min = 48.dp), enabled, MaterialTheme.shapes.small, colors,
    elevation = null, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp), content = content,
)

/** Azione principale sopra il pannello blu. */
@Composable
fun lemonButton(): ButtonColors = LocalGlaze.current.let { ButtonDefaults.buttonColors(it.lemon, it.onLemon) }

@Composable
fun OutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.primary,
    content: @Composable RowScope.() -> Unit,
) = MaterialOutlinedButton(
    onClick, modifier.heightIn(min = 48.dp), enabled, MaterialTheme.shapes.small, ButtonDefaults.outlinedButtonColors(contentColor = color),
    border = BorderStroke(1.5.dp, if (enabled) color.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant),
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp), content = content,
)

@Composable
fun TextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    color: Color = MaterialTheme.colorScheme.primary, content: @Composable RowScope.() -> Unit,
) = MaterialTextButton(
    onClick, modifier, enabled, MaterialTheme.shapes.small, ButtonDefaults.textButtonColors(contentColor = color), contentPadding = contentPadding, content = content,
)
