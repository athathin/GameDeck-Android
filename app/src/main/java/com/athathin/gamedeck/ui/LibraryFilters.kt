package com.athathin.gamedeck.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.Sort

/** "Sort & filter": how the library is ordered, and the filters that don't fit in the row of chips. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                     containerColor = Deck.Panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            FilterGroup("Show") {
                Chip("Favorites", vm.onlyFavorites, leading = Icons.Filled.Favorite) { vm.onlyFavorites = !vm.onlyFavorites }
                for (status in vm.statusesInUse())
                    Chip(status, vm.onlyStatus == status) { vm.onlyStatus = if (vm.onlyStatus == status) null else status }
            }
            FilterGroup("Sort by") {
                for (sort in Sort.entries) Chip(sort.label, vm.sort == sort) { vm.sort = sort }
            }
            FilterGroup("Rating") {
                Chip("Any", vm.minRating == 0) { vm.minRating = 0 }
                for (stars in 3..5) Chip(if (stars == 5) "5 ★" else "$stars ★ or more", vm.minRating == stars) {
                    vm.minRating = if (vm.minRating == stars) 0 else stars
                }
            }
            val sources = vm.sourcesInUse()
            if (sources.size > 1) FilterGroup("Launcher") {
                for (source in sources) Chip(source, vm.onlySource == source) { vm.onlySource = if (vm.onlySource == source) null else source }
            }
            val genres = vm.genresInUse()
            if (genres.isNotEmpty()) FilterGroup("Genre") {
                for (genre in genres) Chip(genre, vm.onlyGenre == genre) { vm.onlyGenre = if (vm.onlyGenre == genre) null else genre }
            }

            if (vm.activeFilters() > 0)
                TextButton(onClick = vm::resetFilters, modifier = Modifier.padding(top = 8.dp)) { Text("Reset", color = Deck.Accent) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(title: String, chips: @Composable () -> Unit) {
    Text(title, fontSize = 13.sp, color = Deck.Muted, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { chips() }
}
