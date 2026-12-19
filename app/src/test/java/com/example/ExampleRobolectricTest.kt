package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.core.CoreVisualState
import com.example.core.JarvisEngine
import com.example.core.PendingActionRequest
import com.example.core.ThemeMode
import com.example.ui.components.HolographicCore
import com.example.ui.components.PermissionConfirmDialog
import com.example.ui.theme.JarvisTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app metadata and firebase database config exist`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Jarvis AI", context.getString(R.string.app_name))
        assertTrueNotBlank(context.getString(R.string.firestore_database_id))
    }

    @Test
    fun `holographic core renders across themes`() {
        composeRule.setContent {
            JarvisTheme(themeMode = ThemeMode.DARK) {
                HolographicCore(state = CoreVisualState.THINKING, amplitude = 0.6f)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("jarvis_holographic_core").assertIsDisplayed()
    }

    @Test
    fun `permission dialog exposes approve and deny controls`() {
        val req = PendingActionRequest(
            id = "req_1",
            title = "Open External Site",
            description = "Confirm launching example.com",
            engine = JarvisEngine.BROWSER,
            actionType = "LAUNCH_URL",
            payload = "https://example.com",
            riskLabel = "External Browser",
            confirmLabel = "Open Site"
        )
        composeRule.setContent {
            JarvisTheme(themeMode = ThemeMode.LIGHT) {
                PermissionConfirmDialog(request = req, onApprove = {}, onDeny = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permission_approve_button").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_deny_button").assertIsDisplayed()
    }

    private fun assertTrueNotBlank(value: String) {
        assertEquals(true, value.isNotBlank())
    }
}
