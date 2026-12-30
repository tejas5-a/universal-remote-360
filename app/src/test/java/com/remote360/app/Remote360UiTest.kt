package com.remote360.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.ThemeMode
import com.remote360.app.ui.components.ConnectionBadge
import com.remote360.app.ui.components.DPadControl
import com.remote360.app.ui.components.OneWayIrNoticeBanner
import com.remote360.app.ui.components.RockerPill
import com.remote360.app.ui.theme.UniversalRemote360Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Remote360UiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dPadAndRockerButtonsDispatchCommands() {
        var lastPressed = ""
        composeRule.setContent {
            UniversalRemote360Theme(ThemeMode.DARK) {
                DPadControl(
                    onUp = { lastPressed = "UP" },
                    onDown = { lastPressed = "DOWN" },
                    onLeft = { lastPressed = "LEFT" },
                    onRight = { lastPressed = "RIGHT" },
                    onOk = { lastPressed = "OK" }
                )
            }
        }
        composeRule.onNodeWithContentDescription("Up").performClick()
        assertEquals("UP", lastPressed)
        composeRule.onNodeWithText("OK").performClick()
        assertEquals("OK", lastPressed)
        composeRule.onNodeWithContentDescription("Right").performClick()
        assertEquals("RIGHT", lastPressed)
    }

    @Test
    fun badgesAndOneWayIrBannerDisplayHonestly() {
        var volAction = ""
        composeRule.setContent {
            UniversalRemote360Theme(ThemeMode.LIGHT) {
                ConnectionBadge(ConnectionState.ONE_WAY_READY)
                OneWayIrNoticeBanner()
                RockerPill(
                    label = "VOL",
                    onPlus = { volAction = "+" },
                    onMinus = { volAction = "-" }
                )
            }
        }
        composeRule.onNodeWithText("IR Ready").assertIsDisplayed()
        composeRule.onNodeWithText("Infrared is one-way. Sending a signal does not confirm the appliance received it or changed state.").assertIsDisplayed()
        composeRule.onNodeWithText("+").performClick()
        assertEquals("+", volAction)
    }
}
