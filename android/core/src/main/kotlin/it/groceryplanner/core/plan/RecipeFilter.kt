package it.groceryplanner.core.plan

import it.groceryplanner.core.model.Allergen
import it.groceryplanner.core.model.Catalog
import it.groceryplanner.core.model.MealType
import it.groceryplanner.core.model.Profile
import it.groceryplanner.core.model.Recipe
import it.groceryplanner.core.model.RecipeKind

enum class Constraint(val label: String, val relaxable: Boolean) {
    ALLERGENS("Allergeni da evitare", false),
    DIET("Dieta", false),
    ALCOHOL("Senza alcol", false),
    TIME("Tempo di cucina", true),
    DISLIKED("Ingredienti esclusi", true),
}

/** Vincoli rigidi. Nessun punteggio o budget può farli ignorare. */
object RecipeFilter {
    fun violations(recipe: Recipe, profile: Profile): Set<Constraint> = buildSet {
        if (unsafeAllergens(recipe, profile).isNotEmpty()) add(Constraint.ALLERGENS)
        if (recipe.diet > profile.diet.max) add(Constraint.DIET)
        if (profile.avoidAlcohol && recipe.containsAlcohol) add(Constraint.ALCOHOL)
        if (recipe.prudentMinutes > profile.maxMinutes) add(Constraint.TIME)
        if (recipe.ingredients.any { it.ingredientId in profile.dislikedIngredients }) add(Constraint.DISLIKED)
    }

    /** Un allergene "possibile" vale come presente: senza certezza la ricetta non è sicura. */
    fun unsafeAllergens(recipe: Recipe, profile: Profile): Set<Allergen> =
        profile.avoidAllergens intersect (recipe.allergens + recipe.possibleAllergens)

    fun allowed(recipe: Recipe, profile: Profile): Boolean = recipe.verified && violations(recipe, profile).isEmpty()

    fun suits(recipe: Recipe, type: MealType): Boolean =
        (type == MealType.BREAKFAST) == (recipe.kind == RecipeKind.BREAKFAST)

    /** Ricette che il piano può proporre da solo: i contorni non bastano per un pasto. */
    fun candidates(catalog: Catalog, profile: Profile, type: MealType): List<Recipe> =
        selectable(catalog, profile, type).filter { it.kind != RecipeKind.SIDE }

    /** Ricette che si possono scegliere a mano per il pasto. */
    fun selectable(catalog: Catalog, profile: Profile, type: MealType): List<Recipe> =
        catalog.recipes.values.filter { suits(it, type) && allowed(it, profile) }.sortedBy { it.id }

    /** Quante ricette tornerebbero disponibili rinunciando a un solo vincolo. */
    fun recoverable(catalog: Catalog, profile: Profile, type: MealType): Map<Constraint, Int> =
        catalog.recipes.values.filter { suits(it, type) && it.kind != RecipeKind.SIDE }.map { violations(it, profile) }
            .filter { it.size == 1 }.groupingBy { it.single() }.eachCount()
}
