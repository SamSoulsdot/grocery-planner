package it.groceryplanner.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Famiglie di cucina: quelle del catalogo sono troppo specifiche per una scelta sensata. */
@Serializable
enum class CuisineFamily(val label: String, val cuisines: Set<String>) {
    @SerialName("italian") ITALIAN("Italiana", setOf("italiana", "italoamericana")),
    @SerialName("mediterranean") MEDITERRANEAN("Mediterranea", setOf("mediterranea", "greca", "spagnola", "portoghese", "maltese")),
    @SerialName("european") EUROPEAN(
        "Centro e nord Europa",
        setOf(
            "francese", "britannica", "irlandese", "svizzera", "austriaca", "tedesca", "belga", "olandese", "danese", "svedese", "norvegese", "finlandese",
        ),
    ),
    @SerialName("eastern") EASTERN("Est Europa", setOf("ungherese", "polacca", "russa", "ucraina", "lituana", "rumena", "ceca", "balcanica", "georgiana")),
    @SerialName("middle_eastern") MIDDLE_EASTERN(
        "Medio Oriente e Africa",
        setOf("mediorientale", "turca", "libanese", "egiziana", "tunisina", "marocchina", "israeliana", "persiana", "africana", "etiope"),
    ),
    @SerialName("indian") INDIAN("Indiana", setOf("indiana", "pakistana")),
    @SerialName("asian") ASIAN(
        "Asiatica", setOf("cinese", "giapponese", "thailandese", "vietnamita", "coreana", "indonesiana", "filippina", "malese", "asiatica"),
    ),
    @SerialName("latin") LATIN(
        "Latinoamericana", setOf("messicana", "dominicana", "brasiliana", "peruviana", "argentina", "venezuelana", "cubana", "caraibica"),
    ),
    @SerialName("american") AMERICAN("Nordamericana", setOf("americana", "canadese")),
    @SerialName("international") INTERNATIONAL("Internazionale", setOf("internazionale", "neozelandese")),
    ;

    companion object {
        private val byCuisine = entries.flatMap { family -> family.cuisines.map { it to family } }.toMap()

        /** Una cucina sconosciuta, per esempio da un catalogo più recente, resta utilizzabile. */
        fun of(cuisine: String): CuisineFamily = byCuisine[cuisine] ?: INTERNATIONAL
    }
}

val Recipe.family: CuisineFamily get() = CuisineFamily.of(cuisine)

/**
 * Valori per porzione, calcolati dagli ingredienti crudi. Non tengono conto di cottura, scarti e
 * condimenti senza dose: sono stime per orientarsi, non indicazioni mediche.
 */
@Serializable
data class Nutrition(
    val kcal: Double,
    /** Grammi. */
    val protein: Double,
    val carbs: Double,
    val sugars: Double,
    val fat: Double,
    val saturated: Double,
    val fiber: Double,
    /** Milligrammi. */
    val calcium: Double,
    val iron: Double,
    val potassium: Double,
    val vitaminC: Double,
    val vitaminE: Double,
    val vitaminB6: Double,
    /** Microgrammi. */
    val vitaminA: Double,
    val vitaminD: Double,
    val vitaminB12: Double,
    val folate: Double,
) {
    operator fun plus(other: Nutrition) = combine(other) { a, b -> a + b }

    operator fun times(factor: Double) = combine(this) { a, _ -> a * factor }

    private inline fun combine(o: Nutrition, f: (Double, Double) -> Double) = Nutrition(
        f(kcal, o.kcal), f(protein, o.protein), f(carbs, o.carbs), f(sugars, o.sugars), f(fat, o.fat), f(saturated, o.saturated), f(fiber, o.fiber),
        f(calcium, o.calcium), f(iron, o.iron), f(potassium, o.potassium), f(vitaminC, o.vitaminC), f(vitaminE, o.vitaminE), f(vitaminB6, o.vitaminB6),
        f(vitaminA, o.vitaminA), f(vitaminD, o.vitaminD), f(vitaminB12, o.vitaminB12), f(folate, o.folate),
    )

    companion object {
        val ZERO = Nutrition(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    }
}

/** Consumi di riferimento giornalieri del Regolamento (UE) 1169/2011, allegato XIII; per le fibre il valore EFSA. */
object DailyReference {
    const val KCAL = 2000.0
    const val FIBER = 25.0
    const val CALCIUM = 800.0
    const val IRON = 14.0
    const val VITAMIN_A = 800.0
    const val VITAMIN_B6 = 1.4
    const val VITAMIN_B12 = 2.5
    const val VITAMIN_C = 80.0
    const val VITAMIN_D = 5.0
    const val VITAMIN_E = 12.0
    const val FOLATE = 200.0

    /** Parte della giornata che un pasto principale dovrebbe coprire. */
    const val MEAL_SHARE = 0.35
}

/** Che cosa privilegiare fra le ricette già ammesse. Non toglie mai un vincolo e non è una dieta medica. */
@Serializable
enum class NutritionGoal(val label: String, val detail: String) {
    @SerialName("balanced") BALANCED("Bilanciata", "Carboidrati, grassi e proteine nelle proporzioni consigliate, con fibre"),
    @SerialName("protein") PROTEIN("Più proteine", "Carne, pesce, uova, legumi e latticini più presenti"),
    @SerialName("fiber") FIBER("Più fibre", "Legumi, verdure e cereali integrali"),
    @SerialName("vitamins") VITAMINS("Più vitamine", "Piatti ricchi di vitamine A, C, D, E, B6, B12 e folati"),
    @SerialName("iron") IRON("Più ferro", "Legumi, carne e verdure a foglia"),
    @SerialName("calcium") CALCIUM("Più calcio", "Latticini, legumi e verdure a foglia"),
    @SerialName("less_saturated") LESS_SATURATED("Meno grassi saturi", "Meno burro, panna, formaggi e carni grasse"),
    ;

    /** Da 0 a 1: quanto una porzione va nella direzione scelta. */
    fun score(n: Nutrition): Double {
        if (n.kcal < 1) return 0.0
        fun meal(value: Double, daily: Double) = (value / (daily * DailyReference.MEAL_SHARE)).coerceAtMost(1.0)
        val proteinShare = n.protein * 4 / n.kcal
        val fiberDensity = n.fiber / n.kcal * 100
        return when (this) {
            BALANCED -> listOf(
                within(n.carbs * 4 / n.kcal, 0.45, 0.60), within(n.fat * 9 / n.kcal, 0.20, 0.35), within(proteinShare, 0.12, 0.25),
                (fiberDensity / 1.25).coerceAtMost(1.0), within(n.saturated * 9 / n.kcal, 0.0, 0.10),
            ).average()
            // Soglie del Regolamento (CE) 1924/2006: "ad alto contenuto" dal 20% di energia proteica e da 3 g di fibre per 100 kcal.
            PROTEIN -> (ramp(proteinShare, 0.08, 0.25) + (n.protein / 30).coerceAtMost(1.0)) / 2
            FIBER -> ((fiberDensity / 3).coerceAtMost(1.0) + meal(n.fiber, DailyReference.FIBER)) / 2
            VITAMINS -> listOf(
                meal(n.vitaminA, DailyReference.VITAMIN_A), meal(n.vitaminC, DailyReference.VITAMIN_C), meal(n.vitaminD, DailyReference.VITAMIN_D),
                meal(n.vitaminE, DailyReference.VITAMIN_E), meal(n.vitaminB6, DailyReference.VITAMIN_B6), meal(n.vitaminB12, DailyReference.VITAMIN_B12),
                meal(n.folate, DailyReference.FOLATE),
            ).average()
            IRON -> meal(n.iron, DailyReference.IRON)
            CALCIUM -> meal(n.calcium, DailyReference.CALCIUM)
            LESS_SATURATED -> 1 - ramp(n.saturated * 9 / n.kcal, 0.04, 0.18)
        }
    }

    private fun ramp(value: Double, from: Double, to: Double) = ((value - from) / (to - from)).coerceIn(0.0, 1.0)

    /** 1 dentro l'intervallo consigliato, poi cala fino a zero a 25 punti di distanza. */
    private fun within(value: Double, low: Double, high: Double): Double =
        (1 - (maxOf(low - value, value - high, 0.0) / 0.25)).coerceAtLeast(0.0)

    companion object {
        /** Media degli obiettivi scelti; null se non ce ne sono o se la ricetta non ha valori affidabili. */
        fun score(goals: Set<NutritionGoal>, nutrition: Nutrition?): Double? =
            if (goals.isEmpty() || nutrition == null) null else goals.sumOf { it.score(nutrition) } / goals.size
    }
}
