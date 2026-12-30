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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A field of an app that gives back what it takes of the text, [answer] milliseconds later. */
@OptIn(ExperimentalTestApi::class)
internal fun field(
    answer: Long,
    selectOnFocus: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Unspecified,
    value: String = "150,00",
    take: (String) -> String = { it },
    test: ComposeUiTest.(MutableState<String>) -> Unit,
) {
    runComposeUiTest {
        val app: MutableState<String> = mutableStateOf(value)
        setContent {
            val scope = rememberCoroutineScope()
            var text: String by app
            SelectableTextField(
                value = text,
                onValueChange = { new ->
                    if (answer == 0L) {
                        text = take(new)
                    } else {
                        scope.launch {
                            delay(answer)
                            text = take(new)
                        }
                    }
                },
                selectOnFocus = selectOnFocus,
                textStyle = TextStyle.Default,
                enabled = true,
                readOnly = false,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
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

@OptIn(ExperimentalTestApi::class)
internal val ComposeUiTest.field: SemanticsNodeInteraction
    get() = onNodeWithTag("field")

/** The key of the shortcuts, as the one that selects everything: Command on macOS. */
internal val shortcut: Key =
    if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft

/** One key every two frames, without waiting for the app. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.type(text: String) {
    for (key in text) {
        field.performTextInput(key.toString())
        mainClock.advanceTimeBy(32)
    }
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.shows(text: String, app: MutableState<String>) {
    waitForIdle()
    mainClock.advanceTimeBy(1_000)
    waitForIdle()
    assertEquals(text, app.value)
    val shown = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    assertEquals(text, shown)
}
