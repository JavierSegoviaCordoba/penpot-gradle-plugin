package com.example.design

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Nothing that is typed is lost, also when the app gives it back some time after the key. */
@OptIn(ExperimentalTestApi::class)
class FieldTest {

    @Test
    fun `typed right after the click`() =
        field(answer = 100) { app ->
            field.performMouseInput { click() }
            type("150")
            shows("150", app)
        }

    @Test
    fun `typed before the button of the mouse goes up`() =
        field(answer = 100) { app ->
            field.performMouseInput {
                moveTo(center)
                press()
            }
            type("1")
            field.performMouseInput { release() }
            type("50")
            shows("150", app)
        }

    @Test
    fun `typed right after selecting everything`() =
        field(answer = 100, selectOnFocus = false) { app ->
            field.performMouseInput { click() }
            waitForIdle()
            field.performKeyInput { withKeyDown(selectAllModifier) { pressKey(Key.A) } }
            type("99")
            shows("99", app)
        }

    @Test
    fun `the app answers at once`() =
        field(answer = 0) { app ->
            field.performMouseInput { click() }
            type("150")
            shows("150", app)
        }

    @Test
    fun `what the app doesn't take goes`() =
        field(answer = 100, take = { new -> new.filter(Char::isDigit) }) { app ->
            field.performMouseInput { click() }
            type("1x")
            shows("1", app)
        }

    @Test
    fun `the app changes it while it has the focus`() =
        field(answer = 100) { app ->
            field.performMouseInput { click() }
            waitForIdle()
            app.value = "7"
            shows("7", app)
        }

    /** A field of an app that gives back what it takes of the text, [answer] milliseconds later. */
    private fun field(
        answer: Long,
        selectOnFocus: Boolean = true,
        take: (String) -> String = { it },
        test: ComposeUiTest.(MutableState<String>) -> Unit,
    ) {
        runComposeUiTest {
            val app: MutableState<String> = mutableStateOf("150,00")
            setContent {
                val scope = rememberCoroutineScope()
                var value: String by app
                SelectableTextField(
                    value = value,
                    onValueChange = { new ->
                        if (answer == 0L) {
                            value = take(new)
                        } else {
                            scope.launch {
                                delay(answer)
                                value = take(new)
                            }
                        }
                    },
                    selectOnFocus = selectOnFocus,
                    textStyle = TextStyle.Default,
                    enabled = true,
                    readOnly = false,
                    keyboardOptions = KeyboardOptions.Default,
                    keyboardActions = KeyboardActions.Default,
                    singleLine = true,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = null,
                    cursorBrush = SolidColor(Color.Black),
                    modifier = Modifier.width(200.dp).testTag("field"),
                )
            }
            test(app)
        }
    }

    private val ComposeUiTest.field: SemanticsNodeInteraction
        get() = onNodeWithTag("field")

    // The one that selects everything is Command on macOS
    private val selectAllModifier: Key =
        if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft

    /** One key every two frames, without waiting for the app. */
    private fun ComposeUiTest.type(text: String) {
        for (key in text) {
            field.performTextInput(key.toString())
            mainClock.advanceTimeBy(32)
        }
    }

    private fun ComposeUiTest.shows(text: String, app: MutableState<String>) {
        waitForIdle()
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        assertEquals(text, app.value)
        val shown = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals(text, shown)
    }
}
