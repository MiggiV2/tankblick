package de.mymiggi.tankblick.ui.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.domain.Prices
import de.mymiggi.tankblick.domain.Station
import de.mymiggi.tankblick.ui.common.DataFooter
import de.mymiggi.tankblick.ui.common.MessageBanner
import de.mymiggi.tankblick.ui.common.StationRow
import de.mymiggi.tankblick.ui.theme.TankblickPreviewTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    uiState: FavoritesUiState,
    onRefresh: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
    onStationClick: (String) -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val currentOnReorder by rememberUpdatedState(onReorder)
    val storedStations by rememberUpdatedState(uiState.stations)

    // During a drag, and until the database has stored its result, the list
    // shows this order rather than the stored one. Otherwise the row would
    // jump back for a moment after it is dropped.
    var localOrder by remember { mutableStateOf<List<Station>?>(null) }
    var dragged by remember { mutableStateOf<DragState?>(null) }
    LaunchedEffect(uiState.stations) { if (dragged == null) localOrder = null }
    val stations = localOrder ?: uiState.stations

    fun store(order: List<Station>) {
        localOrder = order
        currentOnReorder(order.map { it.id })
    }

    fun dragBy(dy: Float) {
        val drag = dragged ?: return
        val order = localOrder ?: return
        drag.distance += dy

        val visible = listState.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == drag.stationId } ?: return
        // After a swap the layout lags a frame behind the list. Checking
        // against the old layout would swap the row straight back.
        if (drag.awaitedIndex != null && current.index != drag.awaitedIndex) return
        drag.awaitedIndex = null

        val centre = drag.startOffset + drag.distance + current.size / 2f
        val target = visible.firstOrNull { item ->
            item.key != drag.stationId &&
                order.any { it.id == item.key } &&
                centre >= item.offset && centre < item.offset + item.size
        } ?: return

        val from = order.indexOfFirst { it.id == drag.stationId }
        val to = order.indexOfFirst { it.id == target.key }
        localOrder = order.moved(from, to)
        drag.awaitedIndex = target.index
    }

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            uiState.message?.let { message ->
                item {
                    MessageBanner(
                        message = message,
                        onDismiss = onDismissMessage,
                        onRetry = onRefresh,
                    )
                }
            }

            if (stations.isEmpty()) {
                item { EmptyState() }
            }

            if (stations.size > 1) {
                item { ReorderHint() }
            }

            itemsIndexed(stations, key = { _, station -> station.id }) { index, station ->
                val drag = dragged?.takeIf { it.stationId == station.id }
                val moveUp = stringResource(R.string.favorite_move_up)
                val moveDown = stringResource(R.string.favorite_move_down)
                val liftedElevation = with(LocalDensity.current) { 8.dp.toPx() }

                Column(
                    modifier = Modifier
                        // The dragged row follows the finger; the others
                        // slide out of its way.
                        .then(if (drag == null) Modifier.animateItem() else Modifier)
                        .zIndex(if (drag != null) 1f else 0f)
                        .graphicsLayer {
                            if (drag != null) {
                                val laidOutAt = listState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.key == station.id }?.offset ?: drag.startOffset
                                translationY = drag.startOffset + drag.distance - laidOutAt
                                shadowElevation = liftedElevation
                            }
                        }
                        .background(MaterialTheme.colorScheme.surface)
                        .pointerInput(station.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    val start = listState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key == station.id }
                                        ?: return@detectDragGesturesAfterLongPress
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    localOrder = localOrder ?: storedStations
                                    dragged = DragState(station.id, start.offset)
                                },
                                onDrag = { change, amount ->
                                    if (dragged != null) {
                                        change.consume()
                                        dragBy(amount.y)
                                    }
                                },
                                onDragEnd = {
                                    val order = localOrder
                                    dragged = null
                                    if (order != null && order != storedStations) {
                                        store(order)
                                    } else {
                                        localOrder = null
                                    }
                                },
                                onDragCancel = {
                                    dragged = null
                                    localOrder = null
                                },
                            )
                        }
                        // Dragging needs a finger and a steady hand; screen
                        // reader and switch users get the same through actions.
                        .semantics {
                            customActions = buildList {
                                if (index > 0) {
                                    add(
                                        CustomAccessibilityAction(moveUp) {
                                            store(stations.moved(index, index - 1))
                                            true
                                        },
                                    )
                                }
                                if (index < stations.lastIndex) {
                                    add(
                                        CustomAccessibilityAction(moveDown) {
                                            store(stations.moved(index, index + 1))
                                            true
                                        },
                                    )
                                }
                            }
                        },
                ) {
                    StationRow(
                        station = station,
                        fuelType = uiState.fuelType,
                        onClick = { onStationClick(station.id) },
                        onToggleFavorite = { onToggleFavorite(station.id) },
                        showAddress = true,
                    )
                    HorizontalDivider()
                }
            }

            item { DataFooter() }
        }
    }
}

/**
 * The row being dragged. [startOffset] is where it sat in the list when the
 * drag began, [distance] how far the finger has moved since. [distance] is
 * snapshot state so the row redraws as the finger moves; [awaitedIndex] only
 * guards against swapping twice and is never drawn.
 */
private class DragState(val stationId: String, val startOffset: Int) {
    var distance by mutableFloatStateOf(0f)
    var awaitedIndex: Int? = null
}

@Composable
private fun ReorderHint() {
    Text(
        text = stringResource(R.string.favorites_reorder_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.favorites_empty_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.favorites_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FavoritesScreenPreview() {
    TankblickPreviewTheme() {
        FavoritesScreen(
            uiState = FavoritesUiState(
                stations = listOf(
                    Station(
                        id = "a",
                        name = "ARAL Berlin",
                        brand = "ARAL",
                        street = "Hauptstraße",
                        houseNumber = "1",
                        postCode = "10407",
                        place = "Berlin",
                        latitude = 52.5,
                        longitude = 13.4,
                        isOpen = true,
                        prices = Prices(e5 = 1.859, e10 = 1.799, diesel = 1.749),
                        isFavorite = true,
                        favoriteLabel = "Zuhause",
                    ),
                ),
                lastUpdatedAt = 0L,
            ),
            onRefresh = {},
            onToggleFavorite = {},
            onReorder = {},
            onStationClick = {},
            onDismissMessage = {},
        )
    }
}
