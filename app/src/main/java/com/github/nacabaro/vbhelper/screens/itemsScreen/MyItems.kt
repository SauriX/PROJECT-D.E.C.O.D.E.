package com.github.nacabaro.vbhelper.screens.itemsScreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.github.nacabaro.vbhelper.di.VBHelper
import com.github.nacabaro.vbhelper.navigation.NavigationItems
import com.github.nacabaro.vbhelper.source.ItemsRepository
import com.github.nacabaro.vbhelper.R


@Composable
fun MyItems(
    navController: NavController,
) {
    val application = LocalContext.current.applicationContext as VBHelper
    val itemsRepository = ItemsRepository(application.container.db)
    val ownedItems by itemsRepository.getUserItems().collectAsState(emptyList())
    val evoQuantity by application.container.customItemInventory.evoQuantity.collectAsState(0)
    val evoName = stringResource(R.string.item_evo_name)
    val evoDescription = stringResource(R.string.item_evo_description)
    val devName = stringResource(R.string.item_dev_name)
    val devDescription = stringResource(R.string.item_dev_description)
    val myItems = buildList {
        if (evoQuantity > 0) {
            add(
                CustomItemCatalog.evolutionItem(
                    name = evoName,
                    description = evoDescription,
                    quantity = evoQuantity,
                )
            )
        }
        add(CustomItemCatalog.deEvolutionItem(devName, devDescription))
        addAll(ownedItems.filter { item -> !CustomItemCatalog.isCustom(item.id) })
    }

    var selectedElementIndex by remember { mutableStateOf<Int?>(null) }

    if (myItems.isEmpty()) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(stringResource(R.string.items_no_items))
        }
    } else {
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

        if (selectedElementIndex != null) {
            ItemDialog(
                item = myItems[selectedElementIndex!!],
                onClickUse = {
                    val selectedItem = myItems[selectedElementIndex!!]
                    if (CustomItemCatalog.isEvolution(selectedItem.id)) {
                        navController.navigate(NavigationItems.EvoSelect.route)
                    } else if (CustomItemCatalog.isDeEvolution(selectedItem.id)) {
                        navController.navigate(NavigationItems.DevSelect.route)
                    } else {
                        navController.navigate(
                            NavigationItems.ApplyItem.route.replace(
                                "{itemId}",
                                selectedItem.id.toString(),
                            )
                        )
                    }
                    selectedElementIndex = null
                },
                onClickCancel = { selectedElementIndex = null }
            )
        }
    }
}