package de.mymiggi.tankblick.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.domain.Age
import de.mymiggi.tankblick.ui.common.rememberTickingClock
import de.mymiggi.tankblick.ui.common.text
import de.mymiggi.tankblick.ui.theme.TankblickPreviewTheme

/**
 * Reloading a list, and how stale that list currently is.
 *
 * Null on screens that are not a list: the detail screen shows the age of its
 * one station in its own footer and has nothing to reload.
 */
data class RefreshAction(
    val lastUpdatedAt: Long?,
    val isRefreshing: Boolean,
    val onRefresh: () -> Unit,
)

/**
 * The bar every screen shares.
 *
 * The age of the prices lives here rather than in the list because it decides
 * whether the list is worth reading at all, and the reload button with it: in
 * the list both would scroll away exactly when someone wants them, and
 * pull-to-refresh is invisible and unreachable with a switch or a screen
 * reader.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TankblickTopBar(
    refresh: RefreshAction?,
    onNavigateUp: (() -> Unit)?,
    modifier: Modifier = Modifier,
    now: Long = rememberTickingClock(),
) {
    TopAppBar(
        modifier = modifier,
        // A Column rather than the subtitle slot: that overload is internal in
        // material3 1.4.0.
        title = {
            Column {
                Text(stringResource(R.string.app_name))
                refresh?.let {
                    Text(
                        text = it.lastUpdatedAt
                            ?.let { at ->
                                stringResource(R.string.last_updated, Age.of(at, now).text())
                            }
                            ?: stringResource(R.string.last_updated_never),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        // Two lines of title do not fit the default 64dp.
        expandedHeight = 76.dp,
        navigationIcon = {
            onNavigateUp?.let {
                IconButton(onClick = it) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            }
        },
        actions = {
            refresh?.let {
                IconButton(
                    onClick = it.onRefresh,
                    // A refresh already in flight ignores further taps; a live
                    // button would promise something that does not happen.
                    enabled = !it.isRefreshing,
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                    )
                }
            }
        },
    )
}

@Preview
@Composable
private fun TankblickTopBarPreview() {
    TankblickPreviewTheme {
        TankblickTopBar(
            refresh = RefreshAction(
                lastUpdatedAt = 0L,
                isRefreshing = false,
                onRefresh = {},
            ),
            onNavigateUp = null,
            now = 3 * 60_000L,
        )
    }
}
