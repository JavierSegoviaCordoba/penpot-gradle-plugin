package com.example.design

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import kotlin.test.Test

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
            field.performKeyInput { withKeyDown(shortcut) { pressKey(Key.A) } }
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
}
