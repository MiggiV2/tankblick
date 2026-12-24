package de.mymiggi.tankblick.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.domain.DistanceFormatter
import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.Station

/**
 * One station, as it appears in both the nearby list and the favourites list.
 *
 * [showAddress] adds the full address as a line of its own. The favourites list
 * uses it: those are stations someone returns to, often across town, where the
 * place name alone does not tell two of the same brand apart. In that layout
 * "open" is the normal case and goes unsaid; a closed station is dimmed and
 * says "closed" where its price would be - it has none anyway. In words too,
 * since a colour alone reaches neither screen readers nor everyone's eyes.
 */
@Composable
fun StationRow(
    station: Station,
    fuelType: FuelType,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    showAddress: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val dimmed = showAddress && !station.isOpen
        val contentAlpha = if (dimmed) DIMMED_ALPHA else 1f

        Column(modifier = Modifier.weight(1f).alpha(contentAlpha)) {
            Text(
                text = station.favoriteLabel ?: station.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = station.subtitle(showAddress)
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val address = station.address
            if (showAddress && address.isNotEmpty()) {
                Text(
                    text = address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(modifier = Modifier.alpha(contentAlpha)) {
            if (dimmed) {
                Text(
                    text = stringResource(R.string.station_closed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                PriceText(price = station.prices[fuelType])
            }
        }

        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (station.isFavorite) {
                    Icons.Filled.Favorite
                } else {
                    Icons.Outlined.FavoriteBorder
                },
                contentDescription = stringResource(
                    if (station.isFavorite) R.string.favorite_remove else R.string.favorite_add,
                ),
                tint = if (station.isFavorite) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun Station.subtitle(showAddress: Boolean): String {
    val distance = distanceKm?.let { DistanceFormatter.format(it) }
    // With the address shown, a closed station says so in the price column.
    val status = if (showAddress) {
        null
    } else {
        stringResource(if (isOpen) R.string.station_open else R.string.station_closed)
    }
    // The label replaces the name in the title, so the name moves down here.
    // The place is left out when the address line below names it anyway.
    val name = when {
        favoriteLabel != null -> displayName
        showAddress -> null
        else -> place.takeIf { it.isNotBlank() }
    }
    return listOfNotNull(distance, status, name).joinToString(" · ")
}

/** Visible enough to read, faded enough to tell at a glance that it is closed. */
private const val DIMMED_ALPHA = 0.5f
