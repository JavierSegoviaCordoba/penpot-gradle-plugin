package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal class PenpotMarksTest {

    @Test
    fun `custom marks are declared with a valid name 1`() {
        PenpotMarks.customMarks(listOf("heatmap", "line-chart"))
            .shouldBe(setOf("heatmap", "line-chart") + PenpotScreenReferences.BarMarks)
        shouldThrow<PenpotGenerationException> { PenpotMarks.customMarks(listOf("Line Chart")) }
            .message
            .orEmpty()
            .shouldContain("as `customMarks(\"line-chart\")`")
    }

    @Test
    fun `custom marks can't be a built-in mark 1`() {
        shouldThrow<PenpotGenerationException> { PenpotMarks.customMarks(listOf("material")) }
            .message
            .shouldBe("`@material` is a built-in mark; remove it from `customMarks`")
    }

    @Test
    fun `the marks in the name of a copy are read as the ones of a main 1`() {
        PenpotMarks.ofCopy(listOf("@Text-Field:multiline", "@enter: next", "@focus: start")).run {
            errors.shouldBe(emptyList())
            textField.shouldBe(PenpotTextField.Multiline)
            enter.shouldBe(PenpotEnter.Next)
            focus.shouldBe(PenpotFocus.Start)
            place.shouldBe(PenpotMarks.Place.Copy)
        }
        PenpotMarks.ofCopy(listOf("@clickable: button", "@enter: submit")).run {
            clickable.shouldBe(PenpotClickable.Button)
            enter.shouldBe(PenpotEnter.Submit)
        }
        PenpotMarks.ofCopy(listOf("@heatmap"), customMarks = setOf("heatmap"))
            .custom
            .shouldBe("heatmap")
    }

    @Test
    fun `the lines mark is one of a main, of a copy and of a text 1`() {
        PenpotMarks(annotation = "@lines: title = 2\n@lines: hint = 1").run {
            errors.shouldBeEmpty()
            maxLines.shouldContainExactly(PenpotLines("title", 2), PenpotLines("hint", 1))
        }
        PenpotMarks.ofCopy(listOf("@lines: 2"))
            .maxLines
            .shouldContainExactly(PenpotLines(layer = null, count = 2))
        PenpotTextMarks("title @lines: 3").run {
            name.shouldBe("title")
            lines.shouldBe(3)
        }
        // Another `@` is part of the name of a text
        PenpotTextMarks("jane@example.com").run {
            name.shouldBe("jane@example.com")
            lines.shouldBe(null)
        }
    }

    @Test
    fun `a wrong lines mark says how to write it 1`() {
        listOf("@lines", "@lines: 0", "@lines: two", "@lines: title =").forEach { line ->
            PenpotMarks.ofCopy(listOf(line))
                .errors
                .single()
                .shouldContain("write a number from 1, as `@lines: 2`, or `@lines: title = 2`")
        }
        PenpotMarks.ofCopy(listOf("@lines: 2", "@lines: 3"))
            .errors
            .single()
            .shouldContain("has one maximum of lines, so keep one")
        PenpotMarks.ofText(listOf("@lines: title = 2"))
            .errors
            .single()
            .shouldContain("write `@lines: 2`")
    }

    @Test
    fun `a mark that says how a component is generated is only one of its main 1`() {
        PenpotMarkSets.MainOnly.forEach { key ->
            val line: String = if (key == PenpotMarks.ShadowFromImage) "@$key" else "@$key: x"
            PenpotMarks.ofCopy(listOf(line))
                .errors
                .single()
                .shouldBe(
                    "the name of the copy has `$line`, which says how its component is " +
                        "generated, so it is only a mark of the annotation of its main: move it " +
                        "there, or remove it"
                )
        }
    }

    @Test
    fun `the errors of the marks of a copy say that they are in its name 1`() {
        PenpotMarks.ofCopy(listOf("@enter: later"))
            .errors
            .shouldContainExactly(
                "the name of the copy has `@enter: later`, which isn't a value of `@enter`: write " +
                    "`@enter: next` or `@enter: submit`"
            )
        PenpotMarks.ofCopy(listOf("@focuss: start")).errors.single().run {
            shouldContain("the name of the copy has the unknown mark `@focuss: start`")
            shouldContain("did you mean `@focus: start`?")
        }
        PenpotMarks.ofCopy(listOf("@focus: start", "@focus: end"))
            .errors
            .shouldContain(
                "the name of the copy has `@focus: end`, which isn't a value of `@focus`: write `@focus: start`"
            )
    }

    @Test
    fun `enter is a key of a text field of one line or the button that it clicks 1`() {
        PenpotMarks("@text-field\n@enter: next").errors.shouldBe(emptyList())
        PenpotMarks("@text-field: search\n@enter: submit").enter.shouldBe(PenpotEnter.Submit)
        PenpotMarks("@clickable: button\n@enter: submit").errors.shouldBe(emptyList())
        PenpotMarks("@clickable\n@enter: next")
            .errors
            .single()
            .shouldStartWith("the annotation has `@enter: next` without `@text-field`")
        PenpotMarks("@text-field: multiline\n@enter: submit")
            .errors
            .single()
            .shouldContain("Enter writes a new line in a field of several lines")
        // A copy says it over the marks of its main, which the screen checks
        PenpotMarks.ofCopy(listOf("@enter: next")).errors.shouldBe(emptyList())
    }

    @Test
    fun `the keyboard of a field comes from its marks 1`() {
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
        mapOf("email" to "Email", "number" to "Number", "amount" to "Decimal", "phone" to "Phone")
            .forEach { (value, type) ->
                val field: PenpotTextField? = PenpotMarks("@text-field: $value").textField
                PenpotKeyboard.options(field, null)
                    .code
                    .shouldBe("KeyboardOptions(keyboardType = KeyboardType.$type)")
                PenpotKeyboard.options(field, PenpotEnter.Next)
                    .code
                    .shouldBe(
                        "KeyboardOptions(keyboardType = KeyboardType.$type, imeAction = ImeAction.Next)"
                    )
                PenpotStyledValues.isField("@text-field: $value").shouldBe(true)
            }
        PenpotKeyboard.submit(PenpotTextField.Search, "onSearchClick()")
            .code
            .shouldBe("KeyboardActions(onSearch = { onSearchClick() })")
    }

    @Test
    fun `keys, select on focus and the layers that the focus skips are read the same in a main and a copy 1`() {
        val annotation =
            PenpotMarks(
                "@text-field\n@select-on-focus\n@not-focusable: minus\n@not-focusable: plus\n" +
                    "@key: arrow-up = increment\n@key: shift-tab = previous"
            )
        val copy =
            PenpotMarks.ofCopy(
                listOf(
                    "@select-on-focus",
                    "@not-focusable: minus",
                    "@not-focusable: plus",
                    "@key: arrow-up = increment",
                    "@key:shift-tab=previous",
                )
            )
        for (marks in listOf(annotation, copy)) {
            marks.errors.shouldBe(emptyList())
            marks.selectOnFocus.shouldBe(true)
            marks.notFocusable.shouldContainExactly("minus", "plus")
            marks.keys.shouldContainExactly(
                PenpotKeyBinding(PenpotKey.ArrowUp, PenpotKeyAction.Increment),
                PenpotKeyBinding(PenpotKey.ShiftTab, PenpotKeyAction.Previous),
            )
        }
        PenpotKeyBinding.of("escape = dismiss")
            .shouldBe(PenpotKeyBinding(PenpotKey.Escape, PenpotKeyAction.Dismiss))
        PenpotKeyBinding.of("space = next").shouldBe(null)
        PenpotKeyBinding.of("escape = close").shouldBe(null)
        PenpotKeyBinding.of("escape").shouldBe(null)
    }

    @Test
    fun `a key, select on focus or a layer that the focus skips written wrong is an error 1`() {
        PenpotMarks.ofCopy(listOf("@key: space = next"))
            .errors
            .single()
            .shouldStartWith(
                "the name of the copy has `@key: space = next`, which isn't a key and what it does"
            )
        PenpotMarks("@text-field\n@key: tab = next\n@key: tab = previous")
            .errors
            .single()
            .shouldContain("the key `tab` does one thing, so keep one")
        PenpotMarks("@text-field\n@select-on-focus: yes")
            .errors
            .single()
            .shouldContain("@select-on-focus")
        PenpotMarks("@not-focusable")
            .errors
            .single()
            .shouldContain("the layer that the focus skips")
        PenpotMarks("@clickable\n@select-on-focus")
            .errors
            .single()
            .shouldStartWith("the annotation has `@select-on-focus` without `@text-field`")
        PenpotMarks("@text-field: code\n@key: arrow-up = increment")
            .errors
            .single()
            .shouldStartWith(
                "the annotation has `@key: arrow-up = increment` without `@text-field`"
            )
        PenpotMarks("@text-field\n@enter: next\n@key: enter = submit")
            .errors
            .single()
            .shouldContain("`@key: enter = submit` and `@enter: next`: keep one")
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

    @Test
    fun `a layer inside a main is clicked with the mark clickable in its name 1`() {
        val plain = PenpotMarks.ofLayer(listOf("@clickable"))
        plain.errors.shouldBeEmpty()
        plain.clickable.shouldBe(PenpotClickable.Plain)
        PenpotMarks.ofLayer(listOf("@clickable: button")).clickable.shouldBe(PenpotClickable.Button)
    }

    @Test
    fun `a layer inside a main only takes the mark clickable 1`() {
        PenpotMarks.ofLayer(listOf("@not-focusable: minus"))
            .errors
            .single()
            .shouldStartWith(
                "the name of the layer has `@not-focusable: minus`, but a layer inside a " +
                    "component that isn't a copy is only marked as clicked"
            )
        PenpotMarks.ofLayer(listOf("@clickable: switch"))
            .errors
            .single()
            .shouldContain("a layer inside a component has no selected state")
        PenpotMarks.ofLayer(listOf("@clikable"))
            .errors
            .single()
            .shouldContain("did you mean `@clickable`?")
    }

    @Test
    fun `a row scrolls with the mark scroll in a main, a copy, a layer or a board 1`() {
        PenpotMarks("A row of chips.\n@scroll: horizontal").run {
            errors.shouldBeEmpty()
            scroll.shouldBe(PenpotScroll.Horizontal)
        }
        PenpotMarks.ofCopy(listOf("@scroll: Horizontal")).scroll.shouldBe(PenpotScroll.Horizontal)
        PenpotMarks.ofLayer(listOf("@scroll: horizontal")).run {
            errors.shouldBeEmpty()
            scroll.shouldBe(PenpotScroll.Horizontal)
        }
        PenpotMarks.ofBoard(listOf("@scroll: horizontal")).run {
            errors.shouldBeEmpty()
            scroll.shouldBe(PenpotScroll.Horizontal)
            place.shouldBe(PenpotMarks.Place.Board)
        }
        PenpotMarks(null).scroll.shouldBe(null)
    }

    @Test
    fun `the mark scroll takes the direction horizontal, and a board of a screen takes no other mark 1`() {
        PenpotMarks.ofBoard(listOf("@scroll"))
            .errors
            .shouldContainExactly(
                "the name of the board has `@scroll` without a value: write `@scroll: horizontal`"
            )
        PenpotMarks.ofCopy(listOf("@scroll: vertical"))
            .errors
            .shouldContainExactly(
                "the name of the copy has `@scroll: vertical`, which isn't a value of `@scroll`: " +
                    "write `@scroll: horizontal`"
            )
        PenpotMarks.ofBoard(listOf("@clickable"))
            .errors
            .shouldContainExactly(
                "the name of the board has `@clickable`, but a board of a screen that isn't a " +
                    "copy is only marked as scrolled, with `@scroll: horizontal`, as a " +
                    "calendar, with `@calendar: year`, as the one of a picture with a glow, with " +
                    "`@glow: reflection`, as navigation, with `@navigation`, or with " +
                    "what its texts are, with `@data` or `@string`: " +
                    "make it a copy of a component marked as `@clickable`, or remove it"
            )
        PenpotMarks.ofBoard(listOf("@scrol: horizontal"))
            .errors
            .single()
            .shouldContain("did you mean `@scroll: horizontal`?")
        PenpotMarks("scroll: horizontal")
            .errors
            .shouldContainExactly(
                "the annotation has `scroll: horizontal` without the `@`: write `@scroll: horizontal`"
            )
    }

    @Test
    fun `the mark calendar takes the view, a year in a board and the others in a main 1`() {
        listOf(
                "month" to PenpotCalendarView.Month,
                "week" to PenpotCalendarView.Week,
                "months" to PenpotCalendarView.Months,
            )
            .forEach { (value, view) ->
                val marks = PenpotMarks("@calendar: $value")
                marks.errors.shouldBeEmpty()
                marks.calendar.shouldBe(view)
            }
        with(PenpotMarks.ofBoard(listOf("@calendar: year"))) {
            errors.shouldBeEmpty()
            calendar.shouldBe(PenpotCalendarView.Year)
        }
        PenpotMarks("@clickable").calendar.shouldBe(null)
        listOf("@calendar", "@calendar: day").forEach { mark ->
            PenpotMarks(mark)
                .errors
                .single()
                .shouldContain(
                    "write `@calendar: month` or `@calendar: week` or `@calendar: year` or " +
                        "`@calendar: months`"
                )
        }
        PenpotMarks("@calendar: year").errors.single().shouldContain("`@calendar: months`")
        PenpotMarks.ofBoard(listOf("@calendar: month"))
            .errors
            .single()
            .shouldContain("`@calendar: year`")
        PenpotMarks.ofCopy(listOf("@calendar: month")).errors.size.shouldBe(1)
    }

    @Test
    fun `the mark shrink takes a text and a typography token, only in a main 1`() {
        val marks = PenpotMarks("@shrink: Total value = type.title\n@shrink: label = type.body")
        marks.errors.shouldBeEmpty()
        marks.shrinks.shouldContainExactly(
            PenpotShrink(layer = "Total value", token = "type.title"),
            PenpotShrink(layer = "label", token = "type.body"),
        )
        listOf("@shrink", "@shrink: type.title", "@shrink: value =").forEach { mark ->
            PenpotMarks(mark).errors.single().shouldContain("as `@shrink: value = type.title`")
        }
        PenpotMarks("@shrink: value = type.title\n@shrink: value = type.body")
            .errors
            .single()
            .shouldContain("the text `value` has one smallest size, so keep one")
        PenpotMarks.ofCopy(listOf("@shrink: value = type.title"))
            .errors
            .single()
            .shouldContain("it is only a mark of the annotation of its main")
    }

    @Test
    fun `a field has marks for the variants of its focus and its error 1`() {
        with(PenpotMarks("@text-field\n@focused: motion.fast\n@error: supporting")) {
            errors.shouldBeEmpty()
            focused.shouldBe(true)
            focusedDuration.shouldBe("motion.fast")
            error.shouldBe("supporting")
        }
        with(PenpotMarks("@text-field\n@focused")) {
            focused.shouldBe(true)
            focusedDuration.shouldBe(null)
            error.shouldBe(null)
        }
        PenpotMarks("@clickable\n@focused").errors.single().shouldContain("without `@text-field`")
        PenpotMarks("@clickable\n@error: supporting")
            .errors
            .single()
            .shouldContain("without `@text-field`")
        PenpotMarks("@text-field\n@error").errors.size.shouldBe(1)
        PenpotMarks.ofCopy(listOf("@focused")).errors.size.shouldBe(1)
    }

    @Test
    fun `a field can say which variants have its focus and its error 1`() {
        with(PenpotMarks("@text-field\n@focused: state = typing\n@error: help | state = wrong")) {
            errors.shouldBeEmpty()
            focused.shouldBe(true)
            focusedDuration.shouldBe(null)
            focusedVariant.shouldBe(PenpotStateVariant("state", "typing"))
            error.shouldBe("help")
            errorVariant.shouldBe(PenpotStateVariant("state", "wrong"))
        }
        with(PenpotMarks("@text-field\n@focused: state = typing | motion.fast")) {
            errors.shouldBeEmpty()
            focusedVariant.shouldBe(PenpotStateVariant("state", "typing"))
            focusedDuration.shouldBe("motion.fast")
            focusedChange.shouldBe("state = typing | motion.fast")
        }
        listOf("a = b | c = d", "motion.fast | motion.slow", "state = typing |").forEach { value ->
            PenpotMarks("@text-field\n@focused: $value")
                .errors
                .single()
                .shouldContain("write `@focused: state = typing | motion.fast`")
        }
        with(PenpotMarks("@text-field\n@focused: motion.fast\n@error: help")) {
            focusedVariant.shouldBe(null)
            errorVariant.shouldBe(null)
        }
    }

    @Test
    fun `a copy of a clickable component can say that it isn't clicked 1`() {
        with(PenpotMarks.ofCopy(listOf("@not-clickable"))) {
            errors.shouldBeEmpty()
            isNotClickable.shouldBe(true)
        }
        PenpotMarks.ofCopy(listOf("@navigate: Trips")).isNotClickable.shouldBe(false)
        // In a component, it says which of its copies
        PenpotMarks("@not-clickable").errors.size.shouldBe(1)
    }

    @Test
    fun `the variants that are smaller drawings have a mark with their property 1`() {
        with(PenpotMarks("@calendar: month\n@scaled: size = compact")) {
            errors.shouldBeEmpty()
            scaled?.property.shouldBe("size")
            scaled?.drawn.shouldBe("compact")
        }
        PenpotMarks("@scaled: compact").errors.size.shouldBe(1)
        PenpotMarks("@scaled").errors.size.shouldBe(1)
    }

    @Test
    fun `a main or a copy says the text that it hides in a narrow row 1`() {
        listOf(
                PenpotMarks("@clickable: button\n@collapse: label"),
                PenpotMarks.ofCopy(listOf("@collapse: label")),
            )
            .forEach { marks ->
                marks.errors.shouldBeEmpty()
                marks.collapse.shouldBe("label")
            }
        PenpotMarks("@collapse").errors.single().shouldContain("`@collapse: label`")
        PenpotMarks("@collapse: label\n@collapse: title").errors.size.shouldBe(1)
        PenpotMarks.ofLayer(listOf("@collapse: label")).errors.size.shouldBe(1)
    }

    @Test
    fun `the mark spin has no value, in a main, a copy or a layer 1`() {
        listOf(
                PenpotMarks("@spin"),
                PenpotMarks.ofCopy(listOf("@spin")),
                PenpotMarks.ofLayer(listOf("@spin")),
            )
            .forEach { marks ->
                marks.errors.shouldBeEmpty()
                marks.spins.shouldBe(true)
            }
        PenpotMarks("@clickable").spins.shouldBe(false)
        PenpotMarks("@spin: fast").errors.single().shouldContain("write `@spin`")
        PenpotMarks.ofBoard(listOf("@spin")).errors.size.shouldBe(1)
        PenpotMarks.ofText(listOf("@spin")).errors.size.shouldBe(1)
    }

    @Test
    fun `the mark navigation is one of a main, of a copy and of a board of a screen 1`() {
        listOf(
                PenpotMarks("@navigation"),
                PenpotMarks.ofCopy(listOf("@navigation")),
                PenpotMarks.ofBoard(listOf("@navigation")),
            )
            .forEach { marks ->
                marks.errors.shouldBeEmpty()
                marks.isNavigation.shouldBe(true)
            }
        PenpotMarks(null).isNavigation.shouldBe(false)
        PenpotMarks("@navigation: sidebar").errors.single().shouldContain("`@navigation`")
        PenpotMarks.ofLayer(listOf("@navigation")).errors.single().shouldContain("`@navigation`")
    }

    @Test
    fun `the mark under-construction is one of a whole screen and of its notice 1`() {
        listOf(
                PenpotMarks("@under-construction"),
                PenpotMarks.ofScreen(listOf("@under-construction")),
            )
            .forEach { marks ->
                marks.errors.shouldBeEmpty()
                marks.underConstruction.shouldBe(true)
            }
        PenpotMarks.ofCopy(listOf("@under-construction"))
            .errors
            .single()
            .shouldContain(
                "which is a mark of a whole screen: write it in the name of its board, after its " +
                    "width, as `Home [wide] @under-construction`, or remove it"
            )
        PenpotMarks.ofBoard(listOf("@under-construction"))
            .errors
            .single()
            .shouldContain("`Home [wide] @under-construction`")
        PenpotMarks.ofScreen(listOf("@under-construccion"))
            .errors
            .single()
            .shouldContain("did you mean `@under-construction`?")
        PenpotMarks.ofScreen(listOf("@scroll: horizontal"))
            .errors
            .single()
            .shouldContain("remove the mark")
    }

    @Test
    fun `the mark title is the text of the buttons that go to a whole screen 1`() {
        fun screen(marks: String): PenpotMarks = PenpotMarks.ofScreen(PenpotCopyMarks(marks).marks)
        listOf(
                "@under-construction @title: Póliza: año y más",
                "@title: Póliza: año y más @under-construction",
            )
            .map(::screen)
            .forEach { marks ->
                marks.errors.shouldBeEmpty()
                marks.underConstruction.shouldBe(true)
                marks.title.shouldBe("Póliza: año y más")
            }
        screen("@title: Start").run {
            errors.shouldBeEmpty()
            underConstruction.shouldBe(false)
        }
        listOf("@title", "@title:", "@title: @under-construction").map(::screen).forEach { marks ->
            marks.title.shouldBe(null)
            marks.errors
                .single()
                .shouldContain(
                    "the name of the screen has `@title` without a text: write what the buttons " +
                        "that go to the screen say, as `@title: Start`"
                )
        }
        screen("@title: Start @title: Home")
            .errors
            .shouldContainExactly(
                "the name of the screen has `@title: Start` and `@title: Home`: keep one"
            )
        listOf(
                PenpotMarks("@title: Start"),
                PenpotMarks.ofCopy(listOf("@title: Start")),
                PenpotMarks.ofBoard(listOf("@title: Start")),
                PenpotMarks.ofLayer(listOf("@title: Start")),
                PenpotMarks.ofText(listOf("@title: Start")),
            )
            .forEach { marks ->
                marks.errors
                    .single()
                    .shouldContain("`@title: Start`, which is a mark of a whole screen")
            }
        // In an annotation it is free text
        PenpotMarks("title: the name of the trip").errors.shouldBeEmpty()
    }

    @Test
    fun `the marks in the name of a board aren't its name, and a text keeps its name 1`() {
        fun shape(json: String): PenpotShape = PenpotShape(Json.parseToJsonElement(json).jsonObject)
        val minus: PenpotShape = shape("""{"name": "minus @clickable: button", "type": "frame"}""")
        minus.name.shouldBe("minus")
        minus.layerMarks.shouldContainExactly("@clickable: button")
        minus.clicked.shouldBe(PenpotClickable.Button)
        shape("""{"name": "plus @clickable", "type": "frame"}""")
            .clicked
            .shouldBe(PenpotClickable.Plain)
        shape("""{"name": "plus", "type": "frame", "interactions": ["click"]}""")
            .clicked
            .shouldBe(PenpotClickable.Button)
        shape("""{"name": "tab @clickable: tab", "type": "frame"}""").clicked.shouldBe(null)
        val text: PenpotShape = shape("""{"name": "write @home", "type": "text"}""")
        text.name.shouldBe("write @home")
        text.layerMarks.shouldBeEmpty()
        val chips: PenpotShape = shape("""{"name": "chips @scroll: horizontal", "type": "frame"}""")
        chips.name.shouldBe("chips")
        chips.layerMarks.shouldContainExactly("@scroll: horizontal")
        chips.clicked.shouldBe(null)
    }

    @Test
    fun `the name of a text can have several marks 1`() {
        PenpotTextMarks("title @string: trips.title @lines: 2").run {
            name.shouldBe("title")
            stringMarks.shouldContainExactly("@string: trips.title")
            lines.shouldBe(2)
        }
        PenpotTextMarks("status @data @string").run {
            name.shouldBe("status")
            stringMarks.shouldContainExactly("@data", "@string")
        }
        // A mark has a value, or it ends the name
        PenpotTextMarks("write to me @data now").run {
            name.shouldBe("write to me @data now")
            stringMarks.shouldBeEmpty()
        }
    }

    @Test
    fun `the marks of the strings say what they need 1`() {
        PenpotMarks.ofText(listOf("@data: title")).errors.single().shouldContain("write `@data`")
        PenpotMarks.ofBoard(listOf("@string: title"))
            .errors
            .single()
            .shouldContain("`@string: title`")
        PenpotMarks.ofBoard(listOf("@string")).errors.shouldBeEmpty()
        PenpotMarks.ofCopy(listOf("@string:"))
            .errors
            .single()
            .shouldContain("has `@string:` without a value")
        PenpotMarks.ofText(listOf("@plural: seats"))
            .errors
            .single()
            .shouldContain("write `@plural: {count} seat | {count} seats`")
    }
}
