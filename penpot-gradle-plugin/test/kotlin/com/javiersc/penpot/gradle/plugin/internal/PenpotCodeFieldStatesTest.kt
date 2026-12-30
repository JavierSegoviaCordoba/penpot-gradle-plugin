package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldEndWith
import kotlin.test.Test

/** The cells of a code have its states, so the code can't say the ones of the other fields. */
internal class PenpotCodeFieldStatesTest {

    private val cells: List<String> = listOf("filled", "active", "empty")

    private fun messages(variants: List<String>, vararg facts: PenpotFact): List<String> =
        CodeFieldFixture.generated(cells, variants.map { mapOf("state" to it) }, *facts)
            .violations
            .filter { it.component == "Inputs / code" }
            .map { it.message }

    @Test
    fun `a code that says how its focus is drawn is told that its cells draw it 1`() {
        val focused = PenpotFact.Focused(PenpotStateVariant("state", "typing"))
        val expected: String =
            "it is a `field.type: code`, whose cells have its states and its keys: remove " +
                "`field.focusedVariant: state = typing`"
        messages(listOf("default", "typing"), focused).shouldContainExactly(expected)
        // Without the variant, it isn't asked to draw it
        messages(listOf("default", "sent"), focused).shouldContainExactly(expected)
    }

    @Test
    fun `a code is told all that it says and only what it says 1`() {
        messages(
                listOf("default", "wrong"),
                PenpotFact.Error("help", PenpotStateVariant("state", "wrong")),
                PenpotFact.SelectsAll,
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowUp, PenpotKeyAction.Increment)),
            )
            .shouldContainExactly(
                "it is a `field.type: code`, whose cells have its states and its keys: remove " +
                    "`field.error: help` and `field.selectAll` and " +
                    "`keyboard.keys: arrow-up = increment`"
            )
    }

    @Test
    fun `a code with a hover variant isn't asked to remove what it doesn't say 1`() {
        messages(listOf("default", "hover")).shouldBeEmpty()
    }

    @Test
    fun `a code with a focused variant isn't asked to say it 1`() {
        messages(listOf("default", "focused"))
            .single()
            .shouldEndWith("Compose handles pressed, hover and focus, remove it")
    }
}
