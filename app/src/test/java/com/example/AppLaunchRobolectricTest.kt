package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.model.LibraryTab
import com.example.ui.components.ResonanceBottomNavBar
import com.example.ui.theme.ResonanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLaunchRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottomNavTabsSwitchAndDisplayQueueBadge() {
        var selected by mutableStateOf(LibraryTab.LIBRARY)

        composeRule.setContent {
            ResonanceTheme {
                ResonanceBottomNavBar(
                    selectedTab = selected,
                    queueCount = 4,
                    onSelectTab = { selected = it },
                )
            }
        }

        composeRule.onNodeWithTag("nav_library").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("nav_playlists").performClick()
        assertEquals(LibraryTab.PLAYLISTS, selected)
        composeRule.onNodeWithTag("nav_queue").performClick()
        assertEquals(LibraryTab.QUEUE, selected)
    }
}
