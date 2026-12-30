package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test

/** What a component, a copy or a board says that can't be together. */
internal class PenpotFactErrorsTest {

    private val field = PenpotFact.Field(PenpotTextField.Plain)

    private val focused = PenpotFact.Focused(PenpotStateVariant("state", "typing"))

    private val error = PenpotFact.Error("help", PenpotStateVariant("state", "wrong"))

    private fun errors(vararg facts: PenpotFact): List<String> =
        PenpotFacts(*facts).componentErrors()

    private fun key(key: PenpotKey, action: PenpotKeyAction): PenpotFact =
        PenpotFact.Key(PenpotKeyBinding(key, action))

    @Test
    fun `enter is a key of a text field of one line or the button that it clicks 1`() {
        val next = PenpotFact.Enter(PenpotEnter.Next)
        val submit = PenpotFact.Enter(PenpotEnter.Submit)
        errors(field, next).shouldBeEmpty()
        errors(PenpotFact.Field(PenpotTextField.Search), submit).shouldBeEmpty()
        errors(PenpotFact.Click(), submit).shouldBeEmpty()
        errors(PenpotFact.Click(), next)
            .single()
            .shouldStartWith("the component has `keyboard.enter: next` without `field`")
        errors(PenpotFact.Field(PenpotTextField.Multiline), submit)
            .single()
            .shouldContain("Enter writes a new line in a field of several lines")
        // A copy says it over what its main says, which the screen checks
        PenpotFacts(next).errors("the copy").shouldBeEmpty()
    }

    @Test
    fun `what a field does is only of a field 1`() {
        val up: PenpotFact = key(PenpotKey.ArrowUp, PenpotKeyAction.Increment)
        errors(field, focused, error, PenpotFact.SelectsAll, up).shouldBeEmpty()
        mapOf(
                PenpotFact.SelectsAll to "field.selectAll",
                focused to "field.focusedVariant: state = typing",
                error to "field.error: help",
                up to "keyboard.keys: arrow-up = increment",
            )
            .forEach { (fact, said) ->
                val start = "the component has `$said` without `field`"
                errors(PenpotFact.Click(), fact).single().shouldStartWith(start)
                // A code is a field: what it can't say of itself is in its own rule
                errors(PenpotFact.Field(PenpotTextField.Code), fact).shouldBeEmpty()
            }
    }

    @Test
    fun `how a field is drawn is only of its component 1`() {
        PenpotFacts(field, PenpotFact.SelectsAll).copyErrors().shouldBeEmpty()
        PenpotFacts(field, focused, error)
            .copyErrors()
            .shouldContainExactly(
                "the copy has `field.focusedVariant: state = typing`, which it can't be: say it " +
                    "in its component",
                "the copy has `field.error: help`, which it can't be: say it in its component",
            )
    }

    @Test
    fun `a layer inside a component has no selected state 1`() {
        PenpotFacts(PenpotFact.Click()).layerErrors().shouldBeEmpty()
        PenpotFacts(PenpotFact.Click(PenpotClickable.Switch))
            .layerErrors()
            .single()
            .shouldContain("`click.as: switch`, but a layer inside a component has no selected")
    }

    @Test
    fun `enter does one thing 1`() {
        errors(
                field,
                PenpotFact.Enter(PenpotEnter.Next),
                key(PenpotKey.Enter, PenpotKeyAction.Submit),
            )
            .single()
            .shouldContain("`keyboard.keys: enter = submit` and `keyboard.enter: next`: keep one")
    }

    @Test
    fun `a component is clicked or is written in 1`() {
        errors(PenpotFact.Click(), field).single().shouldContain("has `click` and `field`")
    }

    @Test
    fun `a year is a board of a screen, and the other calendars are components 1`() {
        fun calendar(view: PenpotCalendarView): PenpotFacts = PenpotFacts(PenpotFact.Calendar(view))
        val views: List<PenpotCalendarView> = PenpotCalendarView.entries - PenpotCalendarView.Year
        for (view: PenpotCalendarView in views) {
            calendar(view).componentErrors().shouldBeEmpty()
            calendar(view)
                .boardErrors()
                .single()
                .shouldContain("a board of a screen is only a year")
        }
        val year: PenpotFacts = calendar(PenpotCalendarView.Year)
        year.boardErrors().shouldBeEmpty()
        year.componentErrors().single().shouldContain("`calendar.view: months`")
    }

    @Test
    fun `a component hides one text, and each text has one maximum of lines 1`() {
        errors(PenpotFact.Collapses("label"), PenpotFact.Collapses("title"))
            .single()
            .shouldContain("`room.tooLong: icon` in `label` and `room.tooLong: icon` in `title`")
        errors(PenpotFact.Lines(2, "title"), PenpotFact.Lines(1, "hint")).shouldBeEmpty()
        errors(PenpotFact.Lines(2, "title"), PenpotFact.Lines(PenpotLines.All, "title"))
            .shouldContainExactly(
                "the component has `room.lines: title = 2` and `room.lines: title = all`: the " +
                    "text `title` has one maximum of lines, so keep one"
            )
    }

    @Test
    fun `a state of a screen isn't opened from outside 1`() {
        val opened = PenpotScreenFact.OpenedFromOutside()
        PenpotFacts(opened).screenErrors().shouldBeEmpty()
        PenpotFacts(opened, PenpotScreenFact.State("Orders", "Paid"))
            .screenErrors()
            .single()
            .shouldContain("`screen.outside` and `screen.state: Paid`")
    }
}
