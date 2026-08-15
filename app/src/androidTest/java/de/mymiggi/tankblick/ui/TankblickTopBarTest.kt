package de.mymiggi.tankblick.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import de.mymiggi.tankblick.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Strings come from the resources rather than from literals: the test has to
 * pass on a German device as well as an English one.
 */
class TankblickTopBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val resources
        get() = InstrumentationRegistry.getInstrumentation().targetContext.resources

    @Test
    fun showsHowOldThePricesAreBelowTheTitle() {
        composeRule.setContent {
            TankblickTopBar(
                refresh = RefreshAction(
                    lastUpdatedAt = NOW - 3 * 60_000L,
                    isRefreshing = false,
                    onRefresh = {},
                ),
                onNavigateUp = null,
                now = NOW,
            )
        }

        val age = resources.getQuantityString(R.plurals.age_minutes, 3, 3)
        composeRule.onNodeWithText(resources.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(resources.getString(R.string.last_updated, age))
            .assertIsDisplayed()
    }

    @Test
    fun saysSoWhenNothingHasBeenLoadedYet() {
        composeRule.setContent {
            TankblickTopBar(
                refresh = RefreshAction(
                    lastUpdatedAt = null,
                    isRefreshing = false,
                    onRefresh = {},
                ),
                onNavigateUp = null,
                now = NOW,
            )
        }

        composeRule.onNodeWithText(resources.getString(R.string.last_updated_never))
            .assertIsDisplayed()
    }

    @Test
    fun refreshButtonReportsClicks() {
        var refreshes = 0
        composeRule.setContent {
            TankblickTopBar(
                refresh = RefreshAction(NOW, isRefreshing = false, onRefresh = { refreshes++ }),
                onNavigateUp = null,
                now = NOW,
            )
        }

        composeRule.onNodeWithContentDescription(resources.getString(R.string.action_refresh))
            .assertIsEnabled()
            .performClick()

        assertEquals(1, refreshes)
    }

    /** A second tap is dropped by the view model anyway; an enabled button lies about that. */
    @Test
    fun refreshButtonIsDisabledWhileRefreshing() {
        composeRule.setContent {
            TankblickTopBar(
                refresh = RefreshAction(NOW, isRefreshing = true, onRefresh = {}),
                onNavigateUp = null,
                now = NOW,
            )
        }

        composeRule.onNodeWithContentDescription(resources.getString(R.string.action_refresh))
            .assertIsNotEnabled()
    }

    /** The detail screen shows one station's own age in its footer, not a list's. */
    @Test
    fun aScreenWithoutAListGetsNeitherAgeNorButton() {
        composeRule.setContent {
            TankblickTopBar(
                refresh = null,
                onNavigateUp = {},
                now = NOW,
            )
        }

        composeRule.onNodeWithContentDescription(resources.getString(R.string.action_refresh))
            .assertDoesNotExist()
        composeRule.onNodeWithText(resources.getString(R.string.last_updated_never))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(resources.getString(R.string.action_back))
            .assertIsDisplayed()
    }

    @Test
    fun theTabsHaveNowhereToNavigateUpTo() {
        composeRule.setContent {
            TankblickTopBar(
                refresh = RefreshAction(NOW, isRefreshing = false, onRefresh = {}),
                onNavigateUp = null,
                now = NOW,
            )
        }

        composeRule.onNodeWithContentDescription(resources.getString(R.string.action_back))
            .assertDoesNotExist()
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}
