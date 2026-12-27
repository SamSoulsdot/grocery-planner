package it.groceryplanner.app.ui.list

import androidx.lifecycle.viewModelScope
import it.groceryplanner.app.data.CatalogStore
import it.groceryplanner.app.data.GroceryRepository
import it.groceryplanner.app.ui.WorkspaceViewModel
import it.groceryplanner.core.Workspace
import it.groceryplanner.core.model.ChainId
import it.groceryplanner.core.model.Format
import it.groceryplanner.core.model.MeasureUnit
import it.groceryplanner.core.price.Basket
import it.groceryplanner.core.shopping.CustomItem
import it.groceryplanner.core.shopping.ShoppingLine
import it.groceryplanner.core.shopping.ShoppingList
import it.groceryplanner.core.store.ProductDirectory
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ListViewModel(repository: GroceryRepository, private val catalogs: CatalogStore) : WorkspaceViewModel(repository) {
    private val known = MutableStateFlow<ProductDirectory?>(null)
    val products: StateFlow<ProductDirectory?> = known.asStateFlow()

    init {
        viewModelScope.launch { known.value = catalogs.openData().products }
    }

    fun toggle(line: ShoppingLine) = edit { space -> if (line.checked) space.uncheck(line.id) else space.check(line.id) }

    /** Registra il prezzo alla cassa; con [remember] vale anche per le prossime spese. */
    fun buy(line: ShoppingLine, paidCents: Long?, remember: Boolean) {
        viewModelScope.launch {
            val record = repository.change { space ->
                val current = space.list.lines.firstOrNull { it.id == line.id }
                space.check(line.id, paidCents) to if (remember && paidCents != null && current != null) space.observedPrice(current, paidCents) else null
            }
            record?.let { repository.addPrice(it) }
        }
    }

    fun quantity(id: String, amount: Double?) = edit { it.quantity(id, amount) }
    fun remove(line: ShoppingLine) = edit("${line.ingredient.name}: tolto dalla lista") { it.remove(line.id) }
    fun restore(id: String) = edit { it.restoreLine(id) }
    fun haveAtHome(line: ShoppingLine) = edit("${line.ingredient.name}: aggiunto alla dispensa") { it.haveAtHome(line.id) }

    fun buyAt(line: ShoppingLine, chain: ChainId) = edit { it.buyAt(listOf(line.id), chain) }

    fun saveCustom(id: String?, name: String, quantity: String, cents: Long?) =
        edit { it.saveCustom(CustomItem(id ?: UUID.randomUUID().toString(), name.trim(), quantity.trim(), cents)) }

    fun removeCustom(id: String) = edit { it.removeCustom(id) }
    fun toggleCustom(id: String) = edit { it.toggleCustom(id) }
}

/** Che cosa mettere nel carrello: "2 × 500 g", "600 g (circa 3)". */
fun Basket.describe(line: ShoppingLine): String {
    if (line.ingredient.loose) return Format.amount(amount, line.ingredient)
    return purchases.joinToString(" + ") { purchase ->
        val size = Format.amount(purchase.option.amount, line.ingredient.unit)
        if (purchase.count == 1) size else "${purchase.count} × $size"
    }
}

fun ShoppingLine.quantityText(): String {
    val done = bought ?: return basket.describe(this)
    val inCart = Format.amount(done, ingredient)
    return if (checked) inCart else "ancora ${basket.describe(this)}, hai già $inCart"
}

/** Lista come testo semplice da inviare a un'altra persona. */
fun ShoppingList.asText(space: Workspace): String = buildString {
    appendLine("Lista della spesa" + (stores.singleOrNull()?.first?.let { " da ${it.label}" } ?: ""))
    for ((place, here) in stores) {
        if (stores.size > 1 && here.any { !it.checked }) appendLine().append("Da ").appendLine(place?.label)
        for ((department, lines) in departments) {
            val open = lines.filter { !it.checked && it.chain == place }
            if (open.isEmpty()) continue
            appendLine().appendLine(department)
            for (line in open) appendLine("- ${line.ingredient.name}, ${line.basket.describe(line)}")
        }
    }
    val others = custom.filter { it.id !in customBought }
    if (others.isNotEmpty()) appendLine().appendLine("Altro")
    for (item in others) appendLine("- ${item.name}" + if (item.quantity.isEmpty()) "" else ", ${item.quantity}")
    appendLine().append("Spesa prevista: circa ${Format.euro(space.spendCents)}")
}

val MeasureUnit.fieldLabel: String
    get() = when (this) {
        MeasureUnit.GRAM -> "Quantità in grammi"
        MeasureUnit.MILLILITRE -> "Quantità in millilitri"
        MeasureUnit.PIECE -> "Quanti pezzi"
    }
