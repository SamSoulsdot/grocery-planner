package it.groceryplanner.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.R
import it.groceryplanner.app.ui.theme.LocalTones
import it.groceryplanner.app.ui.theme.Space
import it.groceryplanner.core.model.Format

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = LocalTones.current.control, focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, focusedLabelColor = MaterialTheme.colorScheme.primary,
)

/** Campo di testo su una riga. */
@Composable
fun TextInput(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, help: String? = null, wrong: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, prefix: String? = null, trailing: @Composable (() -> Unit)? = null,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = wrong, supportingText = help?.let { { Text(it) } },
    prefix = prefix?.let { { Text(it) } }, trailingIcon = trailing, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    shape = MaterialTheme.shapes.medium, colors = fieldColors(),
)

@Composable
fun PasswordInput(state: TextFieldState, label: String, modifier: Modifier = Modifier) = OutlinedSecureTextField(
    state, modifier.fillMaxWidth(), label = { Text(label) }, supportingText = { Text("Almeno 8 caratteri") }, shape = MaterialTheme.shapes.medium, colors = fieldColors(),
)

/** Importo in euro scritto all'italiana. Restituisce null finché il testo non è un importo valido. */
@Composable
fun MoneyField(label: String, cents: Long?, onChange: (Long?) -> Unit, modifier: Modifier = Modifier, help: String? = null) {
    var text by rememberSaveable { mutableStateOf(cents?.let { Format.number(it / 100.0, 2) }.orEmpty()) }
    TextInput(
        text,
        {
            text = it
            onChange(Format.parseEuro(it))
        },
        label, modifier, help, wrong = text.isNotEmpty() && Format.parseEuro(text) == null, keyboard = KeyboardType.Decimal, prefix = "€ ",
    )
}

/** Campo di ricerca. */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val state = rememberTextFieldState(query)
    val focus = LocalFocusManager.current
    val notify by rememberUpdatedState(onChange)
    // Ricorda l'ultimo testo comunicato: solo un valore deciso altrove, come un filtro, può sostituire quello che si sta scrivendo.
    var sent by remember { mutableStateOf(query) }
    LaunchedEffect(query) { if (query != sent) state.setTextAndPlaceCursorAtEnd(query) }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            sent = it
            notify(it)
        }
    }
    BasicTextField(
        state, modifier.fillMaxWidth(), lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { focus.clearFocus() },
        decorator = { field ->
            SearchBox {
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    field()
                }
                if (state.text.isNotEmpty()) IconButton({ state.clearText() }, Modifier.offset(x = 10.dp)) { Glyph(R.drawable.ic_close, "Cancella la ricerca") }
            }
        },
    )
}

/** Sembra un campo di ricerca, ma apre la schermata che cerca dappertutto. */
@Composable
fun SearchButton(hint: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    SearchBox(modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick)) {
        Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
private fun SearchBox(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.medium)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium).heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
) {
    Glyph(R.drawable.ic_search, null, tint = MaterialTheme.colorScheme.primary)
    content()
}
