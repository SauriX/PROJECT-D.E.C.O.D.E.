package com.github.nacabaro.vbhelper.screens.itemsScreen

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.github.nacabaro.vbhelper.database.AppDatabase
import com.github.nacabaro.vbhelper.di.VBHelper
import com.github.nacabaro.vbhelper.dtos.ItemDtos
import com.github.nacabaro.vbhelper.source.CurrencyRepository
import com.github.nacabaro.vbhelper.source.ItemsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.github.nacabaro.vbhelper.R

@Composable
fun ItemsStore(
    navController: NavController
) {
    val application = LocalContext.current.applicationContext as VBHelper
    val itemsRepository = ItemsRepository(application.container.db)
    val catalogItems by itemsRepository.getAllItems().collectAsState(emptyList())
    val evoQuantity by application.container.customItemInventory.evoQuantity.collectAsState(0)
    val evolutionItem = CustomItemCatalog.evolutionItem(
        name = stringResource(R.string.item_evo_name),
        description = stringResource(R.string.item_evo_description),
        quantity = evoQuantity,
    )
    val myItems = listOf(evolutionItem) + catalogItems.filter { item ->
        !CustomItemCatalog.isEvolution(item.id)
    }

    var selectedElementIndex by remember { mutableStateOf<Int?>(null) }

    val currencyRepository = application.container.currencyRepository
    val currentCurrency = currencyRepository.currencyValue.collectAsState(0)

    val scope = rememberCoroutineScope()

    if (myItems.isEmpty()) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(stringResource(R.string.items_no_items))
        }
    } else {
        Column() {
            Card(
                modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        R.string.items_store_credits,
                        currentCurrency.value
                    ),
                    modifier = Modifier
                        .padding(8.dp)
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
            ) {
                items(myItems) { index ->
                    ItemElement(
                        item = index,
                        modifier = Modifier
                            .padding(8.dp),
                        onClick = {
                            selectedElementIndex = myItems.indexOf(index)
                        }
                    )
                }
            }
        }
    }


    if (selectedElementIndex != null) {
        ItemDialog(
            item = myItems[selectedElementIndex!!],
            onClickPurchase = {
                val selectedItem = myItems[selectedElementIndex!!]
                scope.launch {
                    val message = if (CustomItemCatalog.isEvolution(selectedItem.id)) {
                        application.container.customItemInventory.purchaseEvo(currencyRepository)
                    } else {
                        purchaseItem(
                            application.container.db,
                            selectedItem,
                            currencyRepository
                        )
                    }
                    Toast.makeText(
                        application.applicationContext,
                        application.getString(message),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onClickCancel = { selectedElementIndex = null }
        )
    }
}

suspend fun purchaseItem(
    db: AppDatabase,
    item: ItemDtos.ItemsWithQuantities,
    currencyRepository: CurrencyRepository
): Int {
    return if (currencyRepository.currencyValue.first() < item.price) {
        R.string.items_not_enough_credits
    } else {
        db
            .itemDao()
            .purchaseItem(
                item.id,
                1
            )

        currencyRepository
            .setCurrencyValue(
                currencyRepository.currencyValue.first() - item.price
            )

        R.string.items_purchase_success
    }
}