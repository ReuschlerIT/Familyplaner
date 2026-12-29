package de.reuschlerit.familyplaner.data

import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Eine Einkaufsliste mit ihren Einträgen (0.28.0). [main] = Hauptliste, die es immer gibt. */
data class ShopList(val id: String, val name: String, val main: Boolean, val items: List<Item<ShoppingItemData>>, val changedAt: Long) {
    val open: List<Item<ShoppingItemData>> get() = items.filter { !it.data.checked }
}

/** Einträge auf ihre Listen verteilen; was auf keiner bekannten Liste steht, gehört zur Hauptliste. Zuletzt geänderte zuerst. */
fun shopLists(familyId: String, lists: List<Item<ShoppingListData>>, items: List<Item<ShoppingItemData>>): List<ShopList> {
    val mainId = ShoppingListData.defaultId(familyId)
    val ids = lists.mapTo(HashSet()) { it.id }
    val byList = items.groupBy { i -> i.data.listId?.takeIf { it in ids } ?: mainId }
    fun build(id: String, name: String, at: Long) = byList[id].orEmpty().let { l -> ShopList(id, name, id == mainId, l, maxOf(at, l.maxOfOrNull { it.updatedAt } ?: 0L)) }
    val main = lists.firstOrNull { it.id == mainId }
    return (lists.filter { it.id != mainId }.map { build(it.id, it.data.name, it.updatedAt) } +
        build(mainId, main?.data?.name ?: ShoppingListData.DEFAULT_NAME, main?.updatedAt ?: 0L)).sortedByDescending { it.changedAt }
}

fun SyncRepository.observeShopLists(): Flow<List<ShopList>> = combine(
    observe(RecordTypes.SHOPPING_LIST, ShoppingListData.serializer()), observe(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()),
) { l, i -> shopLists(familyId.orEmpty(), l, i) }

/** Name der Liste je Eintrag, aber nur für Einträge außerhalb der Hauptliste (Startseite, Widget, Infoscreen). */
fun List<ShopList>.namesByItem(): Map<String, String> = filter { !it.main }.flatMap { l -> l.items.map { it.id to l.name } }.toMap()
