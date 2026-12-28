package it.groceryplanner.app.ui.profile

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import it.groceryplanner.app.R

/** Le parti in cui sono divise le preferenze. Fa parte di una destinazione di navigazione, quindi il nome va conservato. */
@Keep
enum class ProfileSection(val label: String, @DrawableRes val icon: Int) {
    HOUSEHOLD("Chi mangia e quando", R.drawable.ic_group),
    MONEY("Budget e supermercati", R.drawable.ic_payments),
    TASTE("Cucine e obiettivi", R.drawable.ic_skillet),
    FOOD("Dieta, allergie, esclusioni", R.drawable.ic_nutrition),
}
