package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test

internal class PenpotKeyboardTest {

    @Test
    fun `the keyboard of a field is the one of its type 1`() {
        PenpotKeyboard.options(null, null).code.shouldBe("KeyboardOptions.Default")
        PenpotKeyboard.options(PenpotTextField.Search, null)
            .code
            .shouldBe("KeyboardOptions(imeAction = ImeAction.Search)")
        PenpotKeyboard.options(PenpotTextField.Password, PenpotEnter.Submit)
            .code
            .shouldBe(
                "KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)"
            )
        PenpotKeyboard.options(PenpotTextField.Plain, PenpotEnter.Next)
            .code
            .shouldBe("KeyboardOptions(imeAction = ImeAction.Next)")
        mapOf(
                PenpotTextField.Email to "Email",
                PenpotTextField.Number to "Number",
                PenpotTextField.Amount to "Decimal",
                PenpotTextField.Phone to "Phone",
            )
            .forEach { (field, type) ->
                PenpotKeyboard.options(field, null)
                    .code
                    .shouldBe("KeyboardOptions(keyboardType = KeyboardType.$type)")
                PenpotKeyboard.options(field, PenpotEnter.Next)
                    .code
                    .shouldBe(
                        "KeyboardOptions(keyboardType = KeyboardType.$type, imeAction = ImeAction.Next)"
                    )
            }
        PenpotKeyboard.submit(PenpotTextField.Search, "onSearchClick()")
            .code
            .shouldBe("KeyboardActions(onSearch = { onSearchClick() })")
    }

    @Test
    fun `the action of a key is the code that does it 1`() {
        val field =
            PenpotKeyboard.Field(
                value = "count",
                onValueChange = "onCountChange",
                minValue = "1",
                maxValue = "9",
                submit = "onSubmit()",
                dismiss = "onDismiss()",
            )
        PenpotKeyboard.action(PenpotKeyAction.Increment, field)
            .code
            .shouldBe("onCountChange(((count.toIntOrNull() ?: 0) + 1).coerceIn(1, 9).toString())")
        PenpotKeyboard.action(PenpotKeyAction.Decrement, field)
            .code
            .shouldBe("onCountChange(((count.toIntOrNull() ?: 0) - 1).coerceIn(1, 9).toString())")
        PenpotKeyboard.action(PenpotKeyAction.Next, field)
            .code
            .shouldBe("focusManager.moveFocus(FocusDirection.Next)")
        PenpotKeyboard.action(PenpotKeyAction.Submit, field).code.shouldBe("onSubmit()")
        PenpotKeyboard.action(PenpotKeyAction.Dismiss, field).code.shouldBe("onDismiss()")
    }
}
