package it.groceryplanner.core.model

import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

@Serializable
enum class ChainId(val label: String) {
    @SerialName("esselunga") ESSELUNGA("Esselunga"),
    @SerialName("lidl") LIDL("Lidl"),
    @SerialName("eurospin") EUROSPIN("Eurospin"),
    @SerialName("conad") CONAD("Conad"),
    @SerialName("coop") COOP("Coop"),
    @SerialName("aldi") ALDI("ALDI"),
    @SerialName("md") MD("MD");

    val code: String get() = name.lowercase()

    companion object {
        fun fromCode(code: String): ChainId? = entries.firstOrNull { it.code == code }
    }
}

@Serializable
enum class DietPreference(val label: String, val max: Diet) {
    @SerialName("omnivore") OMNIVORE("Onnivora", Diet.MEAT),
    @SerialName("pescatarian") PESCATARIAN("Pescetariana", Diet.FISH),
    @SerialName("vegetarian") VEGETARIAN("Vegetariana", Diet.VEGETARIAN),
    @SerialName("vegan") VEGAN("Vegana", Diet.VEGAN),
}

@Serializable
data class Profile(
    val cap: String? = null,
    /** Il supermercato principale: i costi del piano si calcolano qui. */
    val preferredChain: ChainId? = null,
    /** Altri supermercati dove l'utente va volentieri. */
    val otherChains: Set<ChainId> = emptySet(),
    val people: Int = 2,
    val weeklyBudgetCents: Long = 7000,
    val planDays: Int = 7,
    val mealsPerDay: Int = 2,
    val maxMinutes: Int = 45,
    val diet: DietPreference = DietPreference.OMNIVORE,
    val avoidAllergens: Set<Allergen> = emptySet(),
    val dislikedIngredients: Set<String> = emptySet(),
    val avoidAlcohol: Boolean = false,
    /** Vuoto: tutte le cucine. */
    val cuisines: Set<CuisineFamily> = emptySet(),
    val goals: Set<NutritionGoal> = emptySet(),
    /** Costo di spostamento scelto dall'utente, usato solo per valutare un secondo negozio. */
    val travelCentsPerKm: Int = 25,
) {
    val mealTypes: List<MealType>
        get() = when (mealsPerDay) {
            1 -> listOf(MealType.DINNER)
            2 -> listOf(MealType.LUNCH, MealType.DINNER)
            else -> MealType.entries
        }

    /** Tutti i supermercati scelti, il principale per primo. */
    val chains: List<ChainId> get() = listOfNotNull(preferredChain) + (otherChains - setOfNotNull(preferredChain)).sorted()

    /** Aggiunge o toglie un supermercato. Il primo scelto è il principale; se si toglie, passa al successivo. */
    fun toggleChain(chain: ChainId): Profile = when {
        chain == preferredChain -> withChains(chains - chain)
        chain in otherChains -> copy(otherChains = otherChains - chain)
        else -> withChains(chains + chain)
    }

    /** [chain] diventa il principale; quello di prima resta fra i supermercati scelti. */
    fun withMainChain(chain: ChainId): Profile = withChains(listOf(chain) + (chains - chain))

    private fun withChains(all: List<ChainId>) = copy(preferredChain = all.firstOrNull(), otherChains = all.drop(1).toSet())

    fun problems(): List<String> = buildList {
        if (cap != null && !CAP.matches(cap)) add("Il CAP deve avere 5 cifre")
        if (people !in PEOPLE) add("Le persone devono essere fra ${PEOPLE.first} e ${PEOPLE.last}")
        if (weeklyBudgetCents !in BUDGET) add("Il budget deve essere fra 5 e 1.000 euro")
        if (planDays !in DAYS) add("I giorni devono essere fra ${DAYS.first} e ${DAYS.last}")
        if (mealsPerDay !in MEALS) add("I pasti al giorno devono essere fra ${MEALS.first} e ${MEALS.last}")
        if (maxMinutes !in MINUTES) add("Il tempo deve essere fra ${MINUTES.first} e ${MINUTES.last} minuti")
    }

    companion object {
        val CAP = Regex("\\d{5}")
        val PEOPLE = 1..12
        val BUDGET = 500L..100_000L
        val DAYS = 1..7
        val MEALS = 1..3
        val MINUTES = 10..180
    }
}

/** [amount] null significa "ce l'ho e basta per questa settimana". */
@Serializable
data class PantryItem(val ingredientId: String, val amount: Double? = null)

@Serializable
data class Pantry(val items: List<PantryItem> = emptyList()) {
    fun find(ingredientId: String): PantryItem? = items.firstOrNull { it.ingredientId == ingredientId }

    fun with(item: PantryItem): Pantry = Pantry(items.filterNot { it.ingredientId == item.ingredientId } + item)

    fun without(ingredientId: String): Pantry = Pantry(items.filterNot { it.ingredientId == ingredientId })

    companion object {
        /** Prodotti che quasi tutte le cucine hanno già: si aggiungono solo su richiesta. */
        val BASICS = listOf("sale", "pepe-nero", "olio-evo", "olio-semi", "zucchero", "farina-00", "aceto-vino-bianco")
    }
}

@Serializable
enum class MealType(val label: String) {
    @SerialName("breakfast") BREAKFAST("Colazione"),
    @SerialName("lunch") LUNCH("Pranzo"),
    @SerialName("dinner") DINNER("Cena"),
}

@Serializable
data class Slot(val day: Int, val type: MealType) : Comparable<Slot> {
    override fun compareTo(other: Slot): Int = compareValuesBy(this, other, Slot::day, Slot::type)
}

@Serializable
data class PlannedMeal(
    val slot: Slot,
    /** null: pasto fuori casa o saltato, non genera acquisti. */
    val recipeId: String?,
    val servings: Int,
    val locked: Boolean = false,
    val done: Boolean = false,
)

@Serializable
data class MealPlan(
    @Serializable(with = LocalDateSerializer::class) val startDate: LocalDate,
    val days: Int,
    val meals: List<PlannedMeal>,
    val seed: Int = 0,
    val catalogVersion: String,
    /** Ricette proposte di recente, dalla più nuova: il piano successivo cerca di non riproporle. */
    val recent: List<String> = emptyList(),
) {
    /** Memoria da passare al prossimo piano: queste ricette e poi quelle già ricordate. */
    fun remembered(): List<String> = (meals.mapNotNull { it.recipeId } + recent).distinct().take(MEMORY)

    fun meal(slot: Slot): PlannedMeal? = meals.firstOrNull { it.slot == slot }

    fun date(slot: Slot): LocalDate = startDate.plusDays(slot.day.toLong())

    fun update(slot: Slot, change: (PlannedMeal) -> PlannedMeal): MealPlan =
        copy(meals = meals.map { if (it.slot == slot) change(it) else it })

    val endDate: LocalDate get() = startDate.plusDays(days - 1L)

    companion object {
        /** Circa quattro settimane con pranzo e cena. */
        const val MEMORY = 60
    }
}
