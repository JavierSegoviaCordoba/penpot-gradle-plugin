package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The marks in the names of the copies of a screen, over the ones of their mains. */
internal class PenpotScreensMarksTest {

    private val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } }
          }
        }
        """

    private fun parameter(
        name: String,
        type: String,
        kind: PenpotComponentParameter.Kind,
        doc: String,
        hasDefault: Boolean = false,
    ): PenpotComponentParameter = PenpotComponentParameter(name, type, kind, doc, hasDefault)

    private fun behavior(name: String, type: String): PenpotComponentParameter =
        parameter(name, type, PenpotComponentParameter.Kind.Behavior, "the $name.", true)

    private fun api(
        name: String,
        function: String,
        annotation: String,
        parameters: List<PenpotComponentParameter>,
    ): PenpotComponentApi =
        PenpotComponentApi(
            penpotName = name,
            function = function,
            marks = PenpotMarks(annotation),
            typeParameters = emptyList(),
            parameters = parameters,
            iconFunction = "SampleIcon",
            itemIcons = emptyMap(),
            variants = emptyMap(),
        )

    /**
     * A field, a password whose field is a copy of it in its slot, a button and a tag, which isn't
     * clicked nor edited.
     */
    private val apis: Map<String, PenpotComponentApi> =
        listOf(
                api(
                    "Inputs / field",
                    "Field",
                    "@text-field",
                    listOf(
                        parameter(
                            "value",
                            "String",
                            PenpotComponentParameter.Kind.Value,
                            "the text of the field `value`.",
                        ),
                        parameter(
                            "onValueChange",
                            "(String) -> Unit",
                            PenpotComponentParameter.Kind.Click,
                            "called with the new text when the field `value` is edited.",
                        ),
                        behavior("keyboardOptions", "KeyboardOptions"),
                        behavior("keyboardActions", "KeyboardActions"),
                        behavior("singleLine", "Boolean"),
                        behavior("visualTransformation", "VisualTransformation"),
                    ),
                ),
                api(
                    "Inputs / password",
                    "Password",
                    "@text-field: password",
                    listOf(
                        parameter(
                            "field",
                            "@Composable (visualTransformation: VisualTransformation, " +
                                "keyboardOptions: KeyboardOptions) -> Unit",
                            PenpotComponentParameter.Kind.Slot,
                            "the content of `field`, a copy of `Inputs / field`, which takes " +
                                "the `visualTransformation`, `keyboardOptions` of a password.",
                        )
                    ),
                ),
                api(
                    "Actions / button",
                    "Button",
                    "@clickable: button",
                    listOf(
                        parameter(
                            "onClick",
                            "(() -> Unit)?",
                            PenpotComponentParameter.Kind.Click,
                            "called on a click, or null if it isn't clickable.",
                        )
                    ),
                ),
                api("Cards / tag", "Tag", "", emptyList()),
            )
            .associateBy { it.penpotName }

    private fun field(name: String, marks: String = ""): String =
        """
        {
          "name": "$name", "type": "frame", $marks
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": { "component": "Inputs / field", "group": "Inputs" },
          "children": [{ "name": "value", "type": "text", "text": "$name" }]
        }
        """

    private fun copy(name: String, component: String, marks: String = ""): String =
        """
        {
          "name": "$name", "type": "frame", $marks
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": { "component": "$component", "group": "${component.substringBefore(" /")}" }
        }
        """

    private fun generate(vararg children: String): PenpotGeneratedScreens {
        val boards: String =
            listOf("narrow", "wide").joinToString { width ->
                """
                {
                  "screen": "Home", "width": "$width",
                  "root": {
                    "name": "Home [$width]", "type": "frame", "layout": "flex",
                    "layoutFlexDir": "column", "children": [${children.joinToString()}]
                  }
                }
                """
            }
        return PenpotScreensGenerator(
                screensJson = """{ "screens": [$boards], "components": {}, "images": {} }""",
                tokensJson = tokens,
                apis = apis,
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()
    }

    private val PenpotGeneratedScreens.messages: List<String>
        get() = violations.map { it.message }.distinct()

    @Test
    fun `the field in the slot of a password takes its marks 1`() {
        // The field of the password says in the name of its main that the focus starts in it
        val password: String =
            """
            {
              "name": "secret", "type": "frame", "marks": ["@enter: submit"],
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Inputs / password", "group": "Inputs" },
              "children": [${field("field", """"marks": ["@focus: start"],""")}]
            }
            """
        val generated: PenpotGeneratedScreens = generate(password, copy("send", "Actions / button"))
        generated.drawingViolations.shouldBeEmpty()
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("{ visualTransformation, keyboardOptions ->")
            shouldContain("keyboardOptions = keyboardOptions.copy(imeAction = ImeAction.Done),")
            shouldContain("keyboardActions = KeyboardActions(onDone = { onClick?.invoke() }),")
            shouldContain("modifier = Modifier\n")
            shouldContain(".focusRequester(startFocus),")
        }
    }

    @Test
    fun `a copy of a button that only says that it is clicked is that button 1`() {
        val marked: PenpotGeneratedScreens =
            generate(copy("go", "Actions / button", """"marks": ["@clickable"],"""))
        marked.drawingViolations.shouldBeEmpty()
        marked.files
            .getValue("HomeScreen.kt")
            .shouldBe(generate(copy("go", "Actions / button")).files.getValue("HomeScreen.kt"))
    }

    @Test
    fun `a mark that the component of a copy can't take is a violation 1`() {
        generate(
                copy("chip", "Cards / tag", """"marks": ["@enter: next"],"""),
                copy("badge", "Cards / tag", """"marks": ["@text-field: multiline"],"""),
                copy("pill", "Cards / tag", """"marks": ["@clickable: tab"],"""),
                copy("go", "Actions / button", """"marks": ["@clickable: tab"],"""),
            )
            .messages
            .run {
                shouldContain(
                    "`chip` has `@enter: next` in its name, but `Cards / tag` isn't a text field " +
                        "nor a button: Enter is a key of a text field, so remove the mark from " +
                        "the copy"
                )
                shouldContain(
                    "`badge` has `@text-field: multiline` in its name, but `Cards / tag` isn't " +
                        "a text field: mark the component as `@text-field`, or remove the mark " +
                        "from the copy"
                )
                shouldContain(
                    "`pill` has `@clickable: tab` in its name, but a copy can't draw the state " +
                        "of `Cards / tag`: mark the component as `@clickable: tab`, or the copy " +
                        "as `@clickable: button`"
                )
                shouldContain(
                    "`go` has `@clickable: tab` in its name, but `Actions / button` is " +
                        "`@clickable: button`, which a copy can't change: remove the mark from " +
                        "the copy"
                )
            }
    }

    @Test
    fun `the focus starts in one copy and enter submits with a button 1`() {
        generate(
                field("from", """"marks": ["@focus: start"],"""),
                field("to", """"marks": ["@focus: start", "@enter: submit"],"""),
            )
            .messages
            .run {
                shouldContain(
                    "`from` and `to` have `@focus: start`, and the focus starts in one: keep it in one"
                )
                shouldContain(
                    "`to` has `@enter: submit`, but the board has no copy of a " +
                        "`@clickable: button` that Enter clicks: add one, or write `@enter: next`"
                )
            }
    }

    @Test
    fun `a field whose text wraps has no enter 1`() {
        generate(field("notes", """"marks": ["@text-field: multiline", "@enter: next"],"""))
            .messages
            .shouldContain(
                "`notes` has `@enter: next` and its text has several lines, where Enter writes a " +
                    "new line: remove the mark from the copy"
            )
    }
}
