package com.github.nacabaro.vbhelper.screens.itemsScreen

import com.github.nacabaro.vbhelper.domain.items.ItemType
import com.github.nacabaro.vbhelper.dtos.ItemDtos

/**
 * Custom items live in code so the imported items.db catalog stays unchanged.
 * [EVO_ICON_CODE] is not an effect id and is not passed to [getIconResource].
 */
object CustomItemCatalog {
    const val EVO_ID = -1L
    const val EVO_ICON_CODE = Int.MIN_VALUE

    /**
     * Credits are stored as a Kotlin Int in [com.github.nacabaro.vbhelper.source.CurrencyRepository]
     * (range -2_147_483_648..2_147_483_647). 999999 fits, so this provisional price is used as-is.
     */
    const val EVO_PRICE = 999999

    /**
     * Temporary development grant. Set this to false before a production release.
     * The first time the custom inventory is created, [INITIAL_TEST_EVO_QUANTITY] units
     * are stored for free. An existing quantity or initialization flag is not overwritten,
     * and later launches do not grant the units again.
     */
    const val GRANT_INITIAL_TEST_EVO = true
    const val INITIAL_TEST_EVO_QUANTITY = 4

    const val DEV_ID = -2L
    const val DEV_ICON_CODE = Int.MIN_VALUE + 1

    fun isEvolution(itemId: Long): Boolean = itemId == EVO_ID

    fun isDeEvolution(itemId: Long): Boolean = itemId == DEV_ID

    fun isCustom(itemId: Long): Boolean = isEvolution(itemId) || isDeEvolution(itemId)

    fun evolutionItem(
        name: String,
        description: String,
        quantity: Int,
    ): ItemDtos.ItemsWithQuantities {
        return ItemDtos.ItemsWithQuantities(
            id = EVO_ID,
            name = name,
            description = description,
            itemIcon = EVO_ICON_CODE,
            itemLength = 0,
            price = EVO_PRICE,
            quantity = quantity.coerceAtLeast(0),
            itemType = ItemType.CUSTOM,
        )
    }

    /**
     * DEV is not sold and has no owned quantity. It is always available from My Items.
     */
    fun deEvolutionItem(name: String, description: String): ItemDtos.ItemsWithQuantities {
        return ItemDtos.ItemsWithQuantities(
            id = DEV_ID,
            name = name,
            description = description,
            itemIcon = DEV_ICON_CODE,
            itemLength = 0,
            price = 0,
            quantity = 0,
            itemType = ItemType.CUSTOM,
        )
    }
}
