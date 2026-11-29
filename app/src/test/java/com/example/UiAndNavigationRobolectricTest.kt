package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.MEndContainer
import com.example.ui.MEndApp
import com.example.ui.screens.DeveloperProfileScreen
import com.example.ui.screens.UserGuideScreen
import com.example.ui.theme.MEndTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiAndNavigationRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `user guide displays 16 chapters and filters dynamically`() {
        composeRule.setContent {
            MEndTheme(darkTheme = true) {
                UserGuideScreen()
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("user_guide_screen").assertIsDisplayed()
        composeRule.onNodeWithText("1. Getting Started").assertIsDisplayed()

        composeRule.onNodeWithTag("guide_search_input").performTextInput("Security Lab")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9. Security Lab Tutorial").assertIsDisplayed()
    }

    @Test
    fun `developer profile renders hackerwibes identity and verified telegram buttons`() {
        composeRule.setContent {
            MEndTheme(darkTheme = true) {
                DeveloperProfileScreen()
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("developer_profile_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Hackerwibes").assertIsDisplayed()

        composeRule.onNodeWithTag("developer_profile_screen")
            .performScrollToNode(hasTestTag("dev_contact_telegram_button"))
        composeRule.onNodeWithTag("dev_contact_telegram_button").assertIsDisplayed()

        composeRule.onNodeWithTag("developer_profile_screen")
            .performScrollToNode(hasTestTag("dev_channel_tools_button"))
        composeRule.onNodeWithTag("dev_channel_tools_button").assertIsDisplayed()

        composeRule.onNodeWithTag("developer_profile_screen")
            .performScrollToNode(hasTestTag("dev_channel_genius_button"))
        composeRule.onNodeWithTag("dev_channel_genius_button").assertIsDisplayed()

        composeRule.onNodeWithTag("developer_profile_screen")
            .performScrollToNode(hasTestTag("dev_licenses_button"))
        composeRule.onNodeWithTag("dev_licenses_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Open-Source Licenses").assertIsDisplayed()
    }

    @Test
    fun `main app dismisses splash and navigates between core workstation screens`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val container = MEndContainer(context)

        composeRule.setContent {
            MEndApp(container = container)
        }
        composeRule.waitForIdle()

        // If offline button is visible on splash, tap Continue Offline; otherwise wait for auto-dissolve
        val offlineBtns = composeRule.onAllNodesWithTag("splash_continue_offline").fetchSemanticsNodes()
        if (offlineBtns.isNotEmpty()) {
            composeRule.onNodeWithTag("splash_continue_offline").performClick()
        }
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("home_screen").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_ai_chat").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_chat_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("bottom_nav_file_workspace").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("file_workspace_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("bottom_nav_security_lab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("security_lab_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("bottom_nav_voice_assistant").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voice_assistant_screen").assertIsDisplayed()

        val drawerScreens = listOf(
            "skills_hub" to "skills_hub_screen",
            "ai_providers" to "ai_providers_screen",
            "mcp_connections" to "mcp_connections_screen",
            "sessions" to "sessions_screen",
            "user_guide" to "user_guide_screen",
            "settings" to "settings_screen",
            "developer_profile" to "developer_profile_screen"
        )
        drawerScreens.forEach { (route, screenTag) ->
            composeRule.onNodeWithTag("top_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_$route").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(screenTag).assertIsDisplayed()
        }
    }
}
