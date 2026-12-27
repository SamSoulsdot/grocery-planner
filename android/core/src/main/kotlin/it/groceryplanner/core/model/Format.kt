package it.groceryplanner.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object Format {
    /** "€ 12,30", con uno spazio che non va a capo. Il segno precede il simbolo. */
    fun euro(cents: Long): String {
        val value = BigDecimal.valueOf(abs(cents), 2)
        val text = NumberFormat.getNumberInstance(Locale.ITALY).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }.format(value)
        return (if (cents < 0) "−" else "") + "€\u00A0" + text
    }

    /** Differenza con segno esplicito: "+€ 1,20", "−€ 0,80" oppure "stesso costo". */
    fun euroDelta(cents: Long): String = when {
        cents == 0L -> "stesso costo"
        cents > 0 -> "+" + euro(cents)
        else -> euro(cents)
    }

    fun number(value: Double, decimals: Int = 1): String =
        BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

    /** Quantità leggibile, con passaggio automatico a chili e litri. */
    fun amount(value: Double, unit: MeasureUnit): String = when (unit) {
        MeasureUnit.PIECE -> "${number(value)} pz"
        MeasureUnit.GRAM -> if (value >= 1000) "${number(value / 1000, 2)} kg" else "${tidy(value)} g"
        MeasureUnit.MILLILITRE -> if (value >= 1000) "${number(value / 1000, 2)} l" else "${tidy(value)} ml"
    }

    private fun tidy(value: Double): String = if (value < 10) number(value) else value.roundToInt().toString()

    /** Quantità con l'equivalente in pezzi, utile per l'ortofrutta: "240 g (circa 3)". */
    fun amount(value: Double, ingredient: Ingredient): String {
        val base = amount(value, ingredient.unit)
        val piece = ingredient.pieceAmount ?: return base
        if (!ingredient.loose || ingredient.unit == MeasureUnit.PIECE) return base
        val halves = (value / piece * 2).roundToInt() / 2.0
        return if (halves < 0.5) base else "$base (circa ${half(halves)})"
    }

    /** Mezzi pezzi come si scrivono a mano: "½", "2", "3½". */
    private fun half(value: Double): String {
        val whole = value.toInt()
        return if (value == whole.toDouble()) "$whole" else (if (whole == 0) "" else "$whole") + "½"
    }

    /** Prezzo per chilo, litro o pezzo. */
    fun unitPrice(eurosPerUnit: Double, unit: MeasureUnit): String = when (unit) {
        MeasureUnit.PIECE -> "${euro((eurosPerUnit * 100).roundToLong())}/pz"
        MeasureUnit.GRAM -> "${euro((eurosPerUnit * 100_000).roundToLong())}/kg"
        MeasureUnit.MILLILITRE -> "${euro((eurosPerUnit * 100_000).roundToLong())}/l"
    }

    fun minutes(total: Int): String = when {
        total < 60 -> "$total min"
        total % 60 == 0 -> "${total / 60} h"
        else -> "${total / 60} h ${total % 60} min"
    }

    /** "25 min", oppure "almeno 25 min" se la fonte non dichiara la preparazione. */
    fun time(recipe: Recipe): String = (if (recipe.timeIsPartial) "almeno " else "") + minutes(recipe.totalMinutes)

    /** Numero scritto con la virgola o il punto: "1,5", "1.200", "1.200,50". null se non valido. */
    fun parseNumber(text: String): Double? {
        val clean = text.trim().removePrefix("€").trim()
        val normal = when {
            ',' in clean -> clean.replace(".", "").replace(',', '.')
            THOUSANDS.matches(clean) -> clean.replace(".", "")
            else -> clean
        }
        return if (NUMBER.matches(normal)) normal.toDouble() else null
    }

    fun parseEuro(text: String): Long? = parseNumber(text)?.let { (it * 100).roundToLong() }

    private val THOUSANDS = Regex("\\d{1,3}(\\.\\d{3})+")
    private val NUMBER = Regex("\\d{1,9}(\\.\\d{0,4})?")
}
