package org.munassiq.app.telegram

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.LocalDateTime

class SharedComposeTest {
    @get:Rule val app = createAndroidComposeRule<TelegramActivity>()

    private fun render(content: @Composable () -> Unit) {
        app.awaitText(string(R.string.app_name))
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent { MunassiqTheme(dark = true, content = content) }
        }
    }

    @Test
    fun pullToRefreshRequiresAFullyPulledGesture() {
        var refreshes = 0
        val tag = "refresh-catalog"
        render {
            CatalogPullToRefresh(isRefreshing = false, onRefresh = { refreshes++ }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag(tag)) {
                    items(40) { Text("Listing $it") }
                }
            }
        }
        val list = app.onNodeWithTag(tag)
        list.performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.2f) }
        app.runOnIdle { assertEquals(0, refreshes) }
        list.performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) }
        app.runOnIdle { assertEquals(1, refreshes) }
    }

    @Test
    fun cancellingTimeDoesNotCommitDate() {
        val initial = LocalDateTime.of(2026, 12, 31, 23, 45)
        var picked: LocalDateTime? = null
        render {
            CatalogDateTimeField("Starts", "original", initial, "Original time", "2026-12-31 23:45",
                onManual = {}, onPick = { picked = it })
        }

        app.onNodeWithText("Starts · Original time").performClick()
        app.onNodeWithText(string(R.string.confirm)).performClick()
        app.onNodeWithText(string(R.string.cancel)).performClick()
        app.runOnIdle { assertNull(picked) }
        app.onNodeWithText("Starts · Original time").assertExists()

        app.onNodeWithText("Starts · Original time").performClick()
        app.onNodeWithText(string(R.string.confirm)).performClick()
        app.onNodeWithText(string(R.string.confirm)).performClick()
        app.runOnIdle { assertEquals(initial, picked) }
    }

    @Test
    fun manualDateEntrySurvivesSwitchingBackToPicker() {
        var value by mutableStateOf("2026-12-31 23:45")
        render {
            CatalogDateTimeField("Starts", value, LocalDateTime.of(2026, 12, 31, 23, 45), value, "2026-12-31 23:45",
                onManual = { value = it }, onPick = {})
        }
        app.onNodeWithText(string(R.string.type_manually)).performClick()
        app.onNode(hasSetTextAction()).performTextReplacement("2026-12-31 23:45 test")
        app.onNode(hasSetTextAction()).assertTextContains(" test", substring = true)
        app.onNodeWithText(string(R.string.choose_date_time)).performClick()
        app.onNodeWithText("Starts · 2026-12-31 23:45 test").assertExists()
    }

    @Test
    fun searchImeKeepsQueryAndClearResetsIt() {
        var query by mutableStateOf("")
        render { CatalogSearch(query) { query = it } }
        val search = app.onNode(hasSetTextAction())
        search.performTextInput("مبادرات 12")
        search.performImeAction()
        app.runOnIdle { assertEquals("مبادرات 12", query) }
        app.onNodeWithContentDescription(string(R.string.clear_search)).performClick()
        app.runOnIdle { assertEquals("", query) }
        app.onNodeWithContentDescription(string(R.string.clear_search)).assertDoesNotExist()
    }

    @Test
    fun warningCanBeDismissedAndBusySubmitCannotRun() {
        var visible by mutableStateOf(true)
        var submissions = 0
        render {
            Column {
                if (visible) InlineBanner("Retryable failure", Tone.Warning, onDismiss = { visible = false })
                ProgressButton("Submit", { submissions++ }, busy = true)
            }
        }
        app.onNodeWithText("Submit").assertIsNotEnabled()
        app.onNodeWithContentDescription(string(R.string.close)).performClick()
        app.onNodeWithText("Retryable failure").assertDoesNotExist()
        app.runOnIdle { assertEquals(0, submissions) }
    }

    @Test
    fun dismissingAConfirmationDoesNotInvokeItsAction() {
        var open by mutableStateOf(true)
        var confirmations = 0
        render {
            if (open) CatalogConfirmation("Remove listing", "The draft will be removed.", "Remove",
                onDismiss = { open = false }, destructive = true) {
                confirmations++
                open = false
            }
        }
        app.onNodeWithText(string(R.string.cancel)).performClick()
        app.onNodeWithText("Remove listing").assertDoesNotExist()
        app.runOnIdle { assertEquals(0, confirmations); open = true }
        app.onNodeWithText("Remove").performClick()
        app.runOnIdle { assertEquals(1, confirmations) }
    }

    @Test
    fun dropdownSelectionAndPasswordVisibilityExposeCurrentState() {
        var choice by mutableStateOf("first")
        var visible by mutableStateOf(false)
        render {
            Column {
                CatalogDropdown("Choose place", choice, listOf("first" to "First place", "second" to "Second place")) {
                    choice = it
                }
                PasswordVisibility(visible) { visible = !visible }
                Text(choice)
            }
        }
        app.onNodeWithText("First place").performClick()
        app.onNodeWithText("Second place").performClick()
        app.onNodeWithText("Second place").assertExists()
        app.runOnIdle { assertEquals("second", choice) }
        app.onNodeWithContentDescription(string(R.string.show_password)).performClick()
        app.onNodeWithContentDescription(string(R.string.hide_password)).performClick()
        app.runOnIdle { assertEquals(false, visible) }
    }

    private fun string(id: Int) = app.activity.getString(id)
}
