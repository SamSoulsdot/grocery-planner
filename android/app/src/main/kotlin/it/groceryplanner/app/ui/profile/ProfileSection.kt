package it.groceryplanner.app.ui.profile

import androidx.annotation.Keep

/** Le parti in cui sono divise le preferenze. Fa parte di una destinazione di navigazione, quindi il nome va conservato. */
@Keep
enum class ProfileSection(val label: String) {
    HOUSEHOLD("Chi mangia e quando"),
    MONEY("Budget e supermercati"),
    TASTE("Cucine e obiettivi"),
    FOOD("Dieta, allergie, esclusioni"),
}
