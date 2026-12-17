package com.github.nacabaro.vbhelper.source

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.github.nacabaro.vbhelper.R
import com.github.nacabaro.vbhelper.screens.itemsScreen.CustomItemCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owned counts for items that are not rows in items.db.
 * Currency stays in [CurrencyRepository].
 */
class CustomItemInventory(
    private val dataStore: DataStore<Preferences>,
) {
    private val lock = Mutex()

    private companion object {
        val EVO_QUANTITY = intPreferencesKey("evo_quantity")
        val EVO_INITIALIZED = booleanPreferencesKey("evo_inventory_initialized")
    }

    suspend fun ensureInitialized() = lock.withLock {
        ensureInitializedLocked()
    }

    val evoQuantity: Flow<Int> = dataStore.data.map { preferences ->
        (preferences[EVO_QUANTITY] ?: 0).coerceAtLeast(0)
    }

    suspend fun purchaseEvo(currencyRepository: CurrencyRepository): Int {
        val price = CustomItemCatalog.EVO_PRICE
        return lock.withLock {
            ensureInitializedLocked()
            val balance = currencyRepository.currencyValue.first()
            if (balance < price) {
                R.string.items_not_enough_credits
            } else {
                val nextBalance = balance.toLong() - price.toLong()
                currencyRepository.setCurrencyValue(nextBalance.toInt())
                addEvoLocked(1)
                R.string.items_purchase_success
            }
        }
    }

    /**
     * Runs [block] only when at least one EVO is owned.
     * One unit is removed after [block] returns true. A false result or a thrown
     * error leaves the count unchanged. The stored count is never negative.
     */
    suspend fun runCharged(block: suspend () -> Boolean): Boolean = lock.withLock {
        ensureInitializedLocked()
        val current = evoQuantity.first()
        if (current <= 0) {
            return@withLock false
        }
        if (!block()) {
            return@withLock false
        }
        dataStore.edit { preferences ->
            preferences[EVO_QUANTITY] = current - 1
        }
        true
    }

    private suspend fun ensureInitializedLocked() {
        if (!CustomItemCatalog.GRANT_INITIAL_TEST_EVO) {
            return
        }
        dataStore.edit { preferences ->
            val initialized = preferences[EVO_INITIALIZED] == true
            val hasQuantityRecord = preferences.contains(EVO_QUANTITY)
            if (!initialized && !hasQuantityRecord) {
                preferences[EVO_QUANTITY] = CustomItemCatalog.INITIAL_TEST_EVO_QUANTITY
            }
            if (!initialized) {
                preferences[EVO_INITIALIZED] = true
            }
        }
    }

    private suspend fun addEvoLocked(amount: Int) {
        val current = evoQuantity.first()
        val next = current.toLong() + amount.toLong()
        dataStore.edit { preferences ->
            preferences[EVO_QUANTITY] = next.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
    }
}
