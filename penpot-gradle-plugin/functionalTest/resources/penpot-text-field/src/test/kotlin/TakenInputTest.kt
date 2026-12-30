package com.example.design

import androidx.compose.runtime.MutableState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import kotlin.test.Test
import kotlin.test.assertEquals

/** A field of numbers takes only them, whatever is typed or pasted in it. */
@OptIn(ExperimentalTestApi::class)
class TakenInputTest {

    @Test
    fun `a letter does nothing`() = written("12", KeyboardType.Number) { app ->
        type("a")
        shows("12", app)
        cursor(2)
        type("3b4")
        shows("1234", app)
    }

    @Test
    fun `a letter with answers of the app that take a while does nothing`() =
        written("12", KeyboardType.Number, answer = 100) { app ->
            type("a3b4")
            shows("1234", app)
        }

    @Test
    fun `what is pasted leaves its digits`() = written("", KeyboardType.Number) { app ->
        paste("12 a3")
        shows("123", app)
        cursor(3)
    }

    @Test
    fun `the cursor stays after what is pasted in the middle`() =
        written("1789", KeyboardType.Number) { app ->
            field.performTextInputSelection(TextRange(1))
            paste("a2-3 4x")
            shows("1234789", app)
            cursor(4)
            type("5")
            shows("12345789", app)
        }

    @Test
    fun `a letter over a selection does not delete it`() =
        written("1234", KeyboardType.Number) { app ->
            field.performTextInputSelection(TextRange(1, 3))
            type("a")
            shows("1234", app)
            assertEquals(TextRange(1, 3), selection())
            type("9")
            shows("194", app)
            cursor(2)
        }

    @Test
    fun `undo goes back to before what is pasted`() = written("12", KeyboardType.Number) { app ->
        type("a")
        paste("3 b4")
        shows("1234", app)
        field.performKeyInput { withKeyDown(shortcut) { pressKey(Key.Z) } }
        shows("12", app)
    }

    @Test
    fun `what is deleted goes`() = written("150,00", KeyboardType.Number) { app ->
        field.performKeyInput { pressKey(Key.Backspace) }
        shows("150,0", app)
    }

    @Test
    fun `an amount has one separator`() = written("", KeyboardType.Decimal) { app ->
        type("1.a5,-0")
        shows("1.50", app)
    }

    @Test
    fun `an amount that is pasted loses the separators of its thousands`() {
        mapOf(
                "1.234,50 €" to "1234,50",
                "1,234,567.89" to "1234567.89",
                "1.234.567" to "1234567",
                "-12,5" to "12,5",
            )
            .forEach { (pasted, taken) ->
                written("", KeyboardType.Decimal) { app ->
                    paste(pasted)
                    shows(taken, app)
                    cursor(taken.length)
                }
            }
    }

    @Test
    fun `a phone has its signs`() = written("", KeyboardType.Phone) { app ->
        paste("Call +1 (555) 010-0199.")
        shows(" +1 (555) 010-0199", app)
    }

    @Test
    fun `the other keyboards take everything`() = written("", KeyboardType.Email) { app ->
        type("john@example.com")
        shows("john@example.com", app)
    }

    @Test
    fun `what the app takes is still its own`() =
        written("", KeyboardType.Number, take = { it.take(4) }) { app ->
            paste("12a 34 56")
            shows("1234", app)
        }

    /** A field with [text] and the cursor at its end. */
    private fun written(
        text: String,
        keyboard: KeyboardType,
        answer: Long = 0,
        take: (String) -> String = { it },
        test: ComposeUiTest.(MutableState<String>) -> Unit,
    ) =
        field(answer, selectOnFocus = false, keyboard = keyboard, value = text, take = take) { app ->
            field.performMouseInput { click() }
            waitForIdle()
            field.performTextInputSelection(TextRange(text.length))
            waitForIdle()
            test(app)
        }

    /** The whole [text] at once, as the clipboard gives it. */
    private fun ComposeUiTest.paste(text: String) {
        field.performTextInput(text)
        waitForIdle()
    }

    private fun ComposeUiTest.selection(): TextRange =
        field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun ComposeUiTest.cursor(offset: Int) = assertEquals(TextRange(offset), selection())
}
