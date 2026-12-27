package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.time.Month
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** Generates the screens of the fixtures in `penpot/screens`, with the `basic` components. */
internal class PenpotScreensTest : GradleProjectTest() {

    @Test
    fun `the samples are drawn at the scales of the references 1`() {
        screensProject(screens = { references { it.scale(narrow = 3.0) } }) { generate ->
            tasks.names.shouldNotContain("updatePenpotScreenReferences")
            generate.referenceScales.get().shouldBe(mapOf("narrow" to 3.0, "wide" to 1.0))
            generate.generateFiles()
            generate.samples().shouldContain("scale = 3.0f")
        }
    }

    @Test
    fun `a screen calls the components and draws the board of the window width 1`() {
        screensProject { generate ->
            generate.generateFiles()
            with(generate.generated("HomeScreen")) {
                shouldContain("public fun HomeScreen(\n")
                shouldContain("    title: String,\n")
                shouldContain("    label: String,\n")
                shouldContain("private fun HomeScreenNarrow(")
                // The wide board has a padding without a token, so a box takes its place
                substringBefore("private fun HomeScreenWide(")
                    .shouldNotContain("PenpotScreenFault(")
                substringAfter("private fun HomeScreenWide(").shouldContain("PenpotScreenFault(")
                // The narrow board hugs its layers, so it scrolls
                shouldContain(".verticalScroll(rememberScrollState())")
                shouldContain("SampleTheme.space.md")
                shouldContain("Tag(\n")
                shouldContain("label = label,")
                // The progress of the copy is data of the screen, not the default of the component
                shouldContain("progress = progress,")
                shouldContain("style = SampleTheme.type.body.copy(color = SampleTheme.color.ink)")
            }
            with(generate.samples()) {
                shouldContain("title = \"Welcome\",")
                shouldContain("label = \"New\",")
                shouldContain("progress = 150f / 200f,")
            }
            with(generate.screensReportFile.readText()) {
                shouldContain("Home [narrow]")
                shouldContain("its top padding is 24 without a token: apply a spacing token")
            }
        }
    }

    @Test
    fun `a strict screen that breaks a rule fails the build 1`() {
        screensProject(screens = { strict() }) { generate ->
            shouldThrow<GradleException> { generate.generateFiles() }
                .message
                .shouldContain("Home [wide]: `Home [wide]`: its top padding is 24 without a token")
        }
    }

    @Test
    fun `a strict screen with a copy that keeps a fixed size without a token fails the build 1`() {
        screensProject(
            fixture = "fixed-sizes",
            components = "fixed-sizes-components",
            screens = { strict() },
        ) { generate ->
            with(shouldThrow<GradleException> { generate.generateFiles() }.message.orEmpty()) {
                shouldContain(
                    "Home [narrow]: `chips › fixed chip`: width 120 is fixed without a sizing " +
                        "token, and `Inputs / chip` leaves its width to the layout it is in, so " +
                        "the screen would drop it: apply a sizing token to its width, or make it " +
                        "fill or hug"
                )
                shouldNotContain("filling chip")
            }
        }
    }

    @Test
    fun `a copy that keeps a fixed size without a token is reported without strict 1`() {
        screensProject(fixture = "fixed-sizes", components = "fixed-sizes-components") { generate ->
            generate.generateFiles()
            with(generate.screensReportFile.readText()) {
                shouldContain("`chips › fixed chip`: width 120 is fixed without a sizing token")
                shouldNotContain("filling chip")
            }
        }
    }

    @Test
    fun `a layer that a copy of a screen hides is optional in its component 1`() {
        screensProject { generate ->
            screensFile.writeText(
                screensFile
                    .readText()
                    .replace("\"text\": \"New\"", "\"text\": \"New\", \"hidden\": true")
            )
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            components.kotlinDirectory
                .get()
                .asFile
                .resolve("com/example/design/Tag.kt")
                .readText()
                .shouldContain("    label: String? = null,\n")
            generate.generateFiles()
            // The copy leaves it out, so the screen doesn't draw it
            generate.generated("HomeScreen").shouldNotContain("label = ")
            generate.samples().shouldNotContain("label = \"New\",")
        }
    }

    @Test
    fun `a text that a copy of a screen draws on several lines wraps in its component 1`() {
        screensProject { generate ->
            val components: PenpotGenerateTask = generateTask()
            fun tag(): String {
                components.generateFiles()
                return components.kotlinDirectory
                    .get()
                    .asFile
                    .resolve("com/example/design/Tag.kt")
                    .readText()
            }
            tag().shouldContain("maxLines = 1,")
            screensFile.writeText(
                screensFile
                    .readText()
                    .replace("\"text\": \"New\"", "\"text\": \"New\", \"lines\": 2")
            )
            tag().shouldNotContain("maxLines")
            // Its own texts keep theirs
            generate.generateFiles()
            generate.generated("HomeScreen").shouldContain("maxLines = 1,")
        }
    }

    @Test
    fun `a layer hidden in its main is drawn only by the copies that show it 1`() {
        screensProject { generate ->
            // The main of the tag hides a `subtitle` and a `badge`
            componentsFile.writeText(
                componentsFile
                    .readText()
                    .replaceFirst(
                        Regex("""\{\s*"name": "label","""),
                        """{ "name": "subtitle", "type": "text", "hidden": true, """ +
                            """"growType": "auto-width", "layoutItemHSizing": "auto", """ +
                            """"layoutItemVSizing": "auto", "appliedTokens": """ +
                            """{ "fill": "color.ink", "typography": "type.body" } }, """ +
                            """{ "name": "badge", "type": "rect", "hidden": true, "width": 48, """ +
                            """"height": 48, "fills": [{ "color": "#C8323C", "opacity": 1 }], """ +
                            """"appliedTokens": { "fill": "color.danger", "width": "size.md", """ +
                            """"height": "size.md" } }, { "name": "label",""",
                    )
            )
            // The narrow copy shows them, and the wide one keeps them hidden
            val label = "\"text\": \"New\""
            fun layers(hidden: String): String =
                "$label }, { \"name\": \"subtitle\", \"type\": \"text\", " +
                    "\"text\": \"Beta\"$hidden }, { \"name\": \"badge\", \"type\": \"rect\"$hidden"
            val screens: String = screensFile.readText()
            val narrow: Int = screens.indexOf(label)
            val wide: Int = screens.lastIndexOf(label)
            screensFile.writeText(
                screens.substring(0, narrow) +
                    layers(hidden = "") +
                    screens.substring(narrow + label.length, wide) +
                    layers(hidden = ", \"hidden\": true") +
                    screens.substring(wide + label.length)
            )
            generateTask().generateFiles()
            generate.generateFiles()
            with(generate.generated("HomeScreen")) {
                shouldContain(
                    "            Tag(\n" +
                        "                label = label,\n" +
                        "                subtitle = subtitle,\n" +
                        "                showBadge = true,\n" +
                        "            )\n"
                )
            }
            generate.samples().shouldContain("subtitle = \"Beta\",")
        }
    }

    @Test
    fun `a copy marked as multiline in its name wraps its text 1`() {
        screensProject(fixture = "fields") { generate ->
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            components.kotlinDirectory
                .get()
                .asFile
                .resolve("com/example/design/Field.kt")
                .readText()
                .run {
                    shouldContain("    singleLine: Boolean = true,\n")
                    shouldContain("singleLine = singleLine,")
                }
            generate.generateFiles()
            with(generate.generated("ReportScreen")) {
                // Only the marked copy passes it, and its name is the one without the mark
                split("singleLine = false,").size.shouldBe(2)
                shouldContain("    statusValue: String,\n")
                shouldNotContain("@text-field")
                // The wrap breaks its lines by the minimum widths of the fields, as Penpot
                shouldContain("FlowRow(")
                Regex("""\.width\(SampleTheme\.size\.md\)\s+\.weight\(1f\),""")
                    .findAll(this)
                    .count()
                    .shouldBe(3)
                shouldNotContain("widthIn")
            }
            generate.screensReportFile.readText().shouldNotContain("text-field")
        }
    }

    @Test
    fun `a field whose value is only spaces is empty, so it draws its placeholder 1`() {
        screensProject(fixture = "fields") { generate ->
            generateTask().generateFiles()
            generate.generateFiles()
            with(generate.samples()) {
                shouldContain("notesValue = \"\",")
                shouldContain("subjectValue = \"Late check-in\",")
            }
        }
    }

    @Test
    fun `an example hidden in the main of a field is optional, and a field with a value has it 1`() {
        screensProject(fixture = "placeholder", components = "placeholder-components") { generate ->
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            components.kotlinDirectory
                .get()
                .asFile
                .resolve("com/example/design/Field.kt")
                .readText()
                .shouldContain("    placeholder: String? = null,\n")
            generate.generateFiles()
            with(generate.samples()) {
                shouldContain("subjectValue = \"Late check-in\",")
                shouldContain("subjectPlaceholder = \"Your subject\",")
                shouldContain("notesValue = \"\",")
                shouldContain("notesPlaceholder = \"Your notes\",")
                // Its text is only spaces, so it has no example
                shouldNotContain("statusPlaceholder")
            }
        }
    }

    @Test
    fun `a button hides its text where the row with the title has no room for it 1`() {
        screensProject(fixture = "collapse", components = "collapse-components") { generate ->
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            val design: File = components.kotlinDirectory.get().asFile.resolve("com/example/design")
            // The gap goes with the text, which only is hidden next to an icon
            with(design.resolve("Button.kt").readText()) {
                shouldContain("sampleCollapsible(text = label, gap = spacing)")
                shouldContain("        Row(verticalAlignment = Alignment.CenterVertically) {\n")
            }
            design.resolve("SampleCollapse.kt").exists().shouldBe(true)
            generate.generateFiles()
            with(generate.generated("BookingsScreen")) {
                // The row with the title knows if they fit, and not the one with the button only
                split(".sampleCollapseRow()").size.shouldBe(2)
                substringBefore(".sampleCollapseRow()").shouldNotContain("Text(")
                shouldContain(".sampleCollapseWidth(SampleTheme.size.md)")
                shouldContain(".sampleCollapse(),")
                shouldNotContain("@collapse")
            }
        }
    }

    @Test
    fun `a button that hides its text without an icon or out of a row is a violation 1`() {
        fun violation(from: String, to: String, inComponents: Boolean, message: String) {
            screensProject(fixture = "collapse", components = "collapse-components") { generate ->
                val file: DesignFile = if (inComponents) componentsFile else screensFile
                val json: String = file.readText()
                json.shouldContain(from)
                file.writeText(json.replace(from, to))
                val components: PenpotGenerateTask = generateTask()
                components.generateFiles()
                generate.generateFiles()
                val report: File =
                    if (inComponents) components.componentsReportFile
                    else generate.screensReportFile
                report.readText().shouldContain(message)
            }
        }
        violation(
            from = "\"layoutFlexDir\": \"row\"",
            to = "\"layoutFlexDir\": \"column\"",
            inComponents = false,
            message = "has `@collapse: label` in its name, but it isn't in a row with other layers",
        )
        violation(
            from = "\"layoutFlexDir\": \"row\"",
            to = "\"layoutFlexDir\": \"column\"",
            inComponents = true,
            message = "there is no text `label` next to an icon in a row",
        )
    }

    @Test
    fun `every mark works in the name of a copy 1`() {
        screensProject(
            fixture = "marks",
            components = "marks-components",
            penpot = { components { it.customMarks("worldmap") } },
        ) { generate ->
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            val design: File = components.kotlinDirectory.get().asFile.resolve("com/example/design")
            // The default of a parameter is what the main does, and a copy passes another one
            with(design.resolve("Note.kt").readText()) {
                shouldContain("    singleLine: Boolean = false,\n")
            }
            with(design.resolve("Search.kt").readText()) {
                shouldContain(
                    "    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),\n"
                )
            }
            // `Inputs / quantity`: its keys step the number, between its bounds, move the focus,
            // submit and dismiss, it selects its text on focus, and the focus skips `minus`
            with(design.resolve("Quantity.kt").readText()) {
                shouldContain("    onSubmit: () -> Unit,\n")
                shouldContain("    onDismiss: () -> Unit,\n")
                shouldContain("    selectOnFocus: Boolean = true,\n")
                shouldContain("    minValue: Int = 0,\n")
                shouldContain("    maxValue: Int = Int.MAX_VALUE,\n")
                shouldContain(
                    ".onKey(Key.DirectionUp, action = { onValueChange(((value.toIntOrNull() ?: 0) + 1).coerceIn(minValue, maxValue).toString()) })"
                )
                shouldContain(
                    ".onKey(Key.DirectionDown, action = { onValueChange(((value.toIntOrNull() ?: 0) - 1).coerceIn(minValue, maxValue).toString()) })"
                )
                shouldContain(
                    ".onKey(Key.Tab, shift = true, action = { focusManager.moveFocus(FocusDirection.Previous) })"
                )
                shouldContain(".onKey(Key.Enter, action = { onSubmit() })")
                shouldContain(".onKey(Key.Escape, action = { onDismiss() })")
                shouldContain(".notFocusable()\n")
                shouldContain(
                    "private fun Modifier.notFocusable(): Modifier = focusProperties { canFocus = false }"
                )
            }
            generate.generateFiles()
            generate.screensReportFile.readText().run {
                shouldNotContain("@enter")
                shouldNotContain("@focus")
                shouldNotContain("@text-field")
                shouldNotContain("@clickable")
                shouldNotContain("worldmap")
                shouldNotContain("@key")
                shouldNotContain("@select-on-focus")
                shouldNotContain("@not-focusable")
            }
            with(generate.generated("ContactScreen")) {
                // `name @focus: start @enter: next`: the focus starts in it, and Enter moves it
                shouldContain(
                    "    val startFocus: FocusRequester = remember { FocusRequester() }\n"
                )
                shouldContain("    LaunchedEffect(startFocus) { startFocus.requestFocus() }\n")
                split(".focusRequester(startFocus)").size.shouldBe(2)
                // And in `email @enter: next` and `topic @text-field: search @enter: next`
                split("keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),")
                    .size
                    .shouldBe(4)
                // `message @text-field: multiline` and `summary @text-field`
                shouldContain("singleLine = false,")
                shouldContain("singleLine = true,")
                // `secret @text-field: password @enter: submit` clicks `send @enter: submit`
                shouldContain("visualTransformation = PasswordVisualTransformation(),")
                shouldContain(
                    "keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),"
                )
                shouldContain(
                    "keyboardActions = KeyboardActions(onDone = { onSendClick?.invoke() }),"
                )
                // `search`, whose main is `@enter: submit`, clicks it too, with its search key
                shouldContain(
                    "keyboardActions = KeyboardActions(onSearch = { onSendClick?.invoke() }),"
                )
                // `summary @text-field` keeps the keyboard of `Inputs / note`
                shouldNotContain("KeyboardOptions.Default")
                // `banner @clickable: button`: a copy clicked whole, of a component that isn't
                shouldContain("    onBannerClick: () -> Unit,\n")
                shouldContain(".then(sampleClick(enabled = true, kind = SampleClickKind.Layer, ")
                shouldContain(
                    "Modifier.clickable(role = Role.Button, interactionSource = null, " +
                        "indication = effects, onClick = onBannerClick)"
                )
                // `map @worldmap`: a copy written by hand
                shouldContain("    map: @Composable () -> Unit,\n")
                // `count`, whose main submits with Enter, clicks `send`
                shouldContain("onSubmit = { onSendClick?.invoke() },")
                shouldContain("onDismiss = onCountDismiss,")
                // `amount @select-on-focus @key: arrow-right = increment @key: escape = dismiss`
                shouldContain("selectOnFocus = true,")
                shouldContain(
                    ".onKey(Key.DirectionRight) { onAmountValueChange(((amountValue.toIntOrNull() ?: 0) + 1).coerceIn(0, Int.MAX_VALUE).toString()) }"
                )
                shouldContain(".onKey(Key.Escape) { onAmountDismiss() }")
                shouldContain(
                    ".onKey(Key.Tab, shift = true) { focusManager.moveFocus(FocusDirection.Previous) }"
                )
                shouldContain("    val focusManager: FocusManager = LocalFocusManager.current\n")
                // `row @not-focusable: action`: the focus skips the button in its slot
                shouldContain(".focusProperties { canFocus = false },")
            }
        }
    }

    @Test
    fun `a field has the keyboard of what is written in it, in its component and in a copy 1`() {
        screensProject(
            fixture = "marks",
            components = "marks-components",
            penpot = { components { it.customMarks("worldmap") } },
        ) { generate ->
            componentsFile.writeText(
                componentsFile.readText().replace("\"@text-field\"", "\"@text-field: email\"")
            )
            screensFile.writeText(
                screensFile.readText().replace("\"@text-field: search\"", "\"@text-field: amount\"")
            )
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            val design: File = components.kotlinDirectory.get().asFile.resolve("com/example/design")
            with(design.resolve("Field.kt").readText()) {
                shouldContain("import androidx.compose.ui.text.input.KeyboardType\n")
                shouldContain(
                    "    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),\n"
                )
                shouldContain("    singleLine: Boolean = true,\n")
                shouldContain("    value: String,\n")
            }
            generate.generateFiles()
            with(generate.generated("ContactScreen")) {
                shouldContain("import androidx.compose.ui.text.input.KeyboardType\n")
                // `email @enter: next` keeps the keyboard of its component
                shouldContain(
                    "keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),"
                )
                // `topic @text-field: amount @enter: next` has its own
                shouldContain(
                    "keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),"
                )
            }
        }
    }

    @Test
    fun `a mark that only a main has in the name of a copy is a violation 1`() {
        screensProject(fixture = "fields") { generate ->
            screensFile.writeText(
                screensFile.readText().replace("@text-field: multiline", "@codegen: skip")
            )
            generate.generateFiles()
            generate.screensReportFile
                .readText()
                .shouldContain(
                    "`status`: the name of the copy has `@codegen: skip`, which says how its " +
                        "component is generated, so it is only a mark of the annotation of its " +
                        "main: move it there, or remove it"
                )
        }
    }

    @Test
    fun `enter clicks the button of the board marked to submit 1`() {
        screensProject(
            fixture = "marks",
            components = "marks-components",
            penpot = { components { it.customMarks("worldmap") } },
        ) { generate ->
            val marked: String = screensFile.readText()
            screensFile.writeText(marked.replace("\"@enter:submit\"", "\"@enter: next\""))
            generate.generateFiles()
            generate.screensReportFile
                .readText()
                .shouldContain(
                    "`send` has `@enter: next` in its name, but it is a button: write " +
                        "`@enter: submit` for the button that Enter clicks, or remove it"
                )
            screensFile.writeText(marked.replace("\"@enter:submit\"", "\"@clickable: button\""))
            generate.generateFiles()
            generate.screensReportFile
                .readText()
                .shouldContain(
                    "`secret` and `search` and `count` have `@enter: submit`, and the board has " +
                        "the buttons `row › action` and `banner` and `cancel` and `send`: write `@enter: submit` in the name of " +
                        "the one that Enter clicks only"
                )
        }
    }

    @Test
    fun `a key, a select on focus or a layer that the focus skips that can't work is a violation 1`() {
        screensProject(
            fixture = "marks",
            components = "marks-components",
            penpot = { components { it.customMarks("worldmap") } },
        ) { generate ->
            screensFile.writeText(
                screensFile
                    .readText()
                    .replace("\"@key: arrow-right = increment\"", "\"@key: space = increment\"")
                    .replace("\"@not-focusable: action\"", "\"@not-focusable: label\"")
                    .replace("\"@enter:submit\"", "\"@enter:submit\", \"@select-on-focus\"")
            )
            generate.generateFiles()
            generate.screensReportFile.readText().run {
                shouldContain(
                    "the name of the copy has `@key: space = increment`, which isn't a key and " +
                        "what it does: write `@key: <key> = <action>`, as " +
                        "`@key: arrow-up = increment`, with a key of arrow-up, arrow-down, " +
                        "arrow-left, arrow-right, enter, escape, tab, shift-tab, and an action " +
                        "of increment, decrement, next, previous, submit, dismiss"
                )
                shouldContain(
                    "`row` has `@not-focusable: label` in its name, but `Cards / row` has no " +
                        "copy `label` that the screen draws"
                )
                shouldContain("`send` has `@select-on-focus` in its name")
            }
        }
    }

    @Test
    fun `a row marked to scroll or whose layers Penpot cuts scrolls horizontally 1`() {
        screensProject(fixture = "scroll", screens = { strict() }) { generate ->
            generate.generateFiles()
            with(generate.generated("HistoryScreen")) {
                // In each board, `filters` is marked, `kinds` cuts its layers, `people` shows them
                Regex("""\.horizontalScroll\(rememberScrollState\(\)\)""")
                    .findAll(this)
                    .count()
                    .shouldBe(4)
                shouldContain("import androidx.compose.foundation.horizontalScroll\n")
                shouldContain("import androidx.compose.foundation.rememberScrollState\n")
                shouldContain(
                    "                modifier = Modifier\n" +
                        "                    .fillMaxWidth()\n" +
                        "                    .horizontalScroll(rememberScrollState()),\n"
                )
            }
        }
    }

    @Test
    fun `a row that the design shows at its end starts there 1`() {
        screensProject(fixture = "scroll", screens = { strict() }) { generate ->
            // `kinds`, whose layers are wider than it, and `filters`, whose layers fit in it
            screensFile.writeText(
                Regex(""""name": "(kinds|filters)[^"]*",""").replace(screensFile.readText()) {
                    it.value + """ "layoutJustifyContent": "end","""
                }
            )
            generate.generateFiles()
            val atEnd = ".horizontalScroll(rememberScrollState(initial = Int.MAX_VALUE))"
            with(generate.generated("HistoryScreen")) {
                split(atEnd).size.shouldBe(3)
                split(".horizontalScroll(rememberScrollState())").size.shouldBe(3)
            }
        }
    }

    @Test
    fun `a copy of a row that the design shows at its end starts there 1`() {
        fun copy(name: String, component: String, row: (String) -> String): String =
            """{"name": "$name", "type": "frame", "width": 200, "height": 16,
                "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "layout": "flex",
                "copy": {"component": "$component", "group": "Inputs"}, ${row(texts())}}"""
        fun tabs(justify: String): String =
            copy("tabs", "Inputs / chip-row") { """"layoutFlexDir": "row", $justify $it""" }
        fun card(justify: String): String =
            copy("card", "Cards / filters") {
                """"layoutFlexDir": "column", "children": [
                {"name": "title", "type": "text", "text": "Kinds"},
                {"name": "chips", "marks": ["@scroll: horizontal"], "type": "frame", "layout": "flex",
                "layoutFlexDir": "row", "width": 200, "height": 16, "layoutItemHSizing": "fill",
                $justify $it}]"""
            }
        // Both mains start at their first text
        fun screen(justify: String): String =
            """{"screens": [{"file": "Sample screens", "screen": "Home", "width": "narrow",
                "root": {"name": "Home [narrow]", "type": "frame", "width": 390, "height": 844,
                "layout": "flex", "layoutFlexDir": "column", "children": [
                ${tabs(justify)}, ${card(justify)}]}}],
                "components": {"Inputs / chip-row": [${tabs(justify = "")}],
                "Cards / filters": [${card(justify = "")}]}}"""
        screensProject { generate ->
            componentsFile.writeFixture("components/scroll.json")
            screensFile.writeText(screen(justify = """"layoutJustifyContent": "end","""))
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            generate.generateFiles()
            with(generate.generated("HomeScreen")) {
                shouldContain("    scrollState = rememberScrollState(initial = Int.MAX_VALUE),\n")
                shouldContain(
                    "    chipsScrollState = rememberScrollState(initial = Int.MAX_VALUE),\n"
                )
            }
            screensFile.writeText(screen(justify = ""))
            generate.generateFiles()
            generate.generated("HomeScreen").shouldNotContain("rememberScrollState(initial")
        }
    }

    /** The layers of a row of three texts that doesn't fit in 200. */
    private fun texts(): String =
        listOf("all", "food", "home").joinToString(prefix = "\"children\": [", postfix = "]") {
            """{"name": "$it", "type": "text", "text": "$it", "width": 80, "height": 16,
                "growType": "auto-width"}"""
        }

    @Test
    fun `a strict row marked to scroll whose width hugs its layers fails the build 1`() {
        screensProject(fixture = "scroll", screens = { strict() }) { generate ->
            screensFile.writeText(
                screensFile
                    .readText()
                    // The width of `filters`, the only row 400 wide
                    .replace(
                        Regex(
                            """("layoutItemHSizing": )"fill"(,\s+"layoutItemVSizing": "auto",\s+"width": 400)"""
                        ),
                        "$1\"auto\"$2",
                    )
            )
            shouldThrow<GradleException> { generate.generateFiles() }
                .message
                .shouldContain(
                    "History [narrow]: `filters` is `@scroll: horizontal`, but its width hugs its " +
                        "layers, so they always fit: make it fill its parent or give it a sizing " +
                        "token"
                )
        }
    }

    @Test
    fun `a calendar takes the dates and has as many months in a row as fit 1`() {
        screensProject(components = "calendar-components", screens = { strict() }) { generate ->
            screensFile.writeText(CalendarScreens.json())
            val components: PenpotGenerateTask = generateTask()
            components.generateFiles()
            fun component(name: String): String =
                components.kotlinDirectory
                    .get()
                    .asFile
                    .resolve("com/example/design/$name.kt")
                    .readText()
            with(component("Month")) {
                shouldContain(
                    "public fun Month(\n" +
                        "    weekday: (DayOfWeek) -> String,\n" +
                        "    dayState: @Composable (LocalDate) -> DayState,\n" +
                        "    onDayClick: ((LocalDate) -> Unit)?,\n" +
                        "    modifier: Modifier = Modifier,\n" +
                        "    state: CalendarState = rememberCalendarState(),\n" +
                        "    isDayEnabled: (LocalDate) -> Boolean = { true },\n" +
                        "    userScrollEnabled: Boolean = true,\n" +
                        "    title: ((YearMonth) -> String?)? = null,\n"
                )
                shouldContain("public fun MonthYears(\n")
                shouldContain("minWidth = SampleTheme.size.month,")
                // In `Month` and in `MonthYears`
                Regex("outDateStyle = OutDateStyle.EndOfGrid").findAll(this).count().shouldBe(2)
                // The letters are in the columns of the days: 7 of the same width
                shouldContain("daysOfWeek(firstDayOfWeek).forEach { dayOfWeek ->")
                shouldContain("modifier = Modifier.weight(1f),")
                // A day is as big as in the design, or as its column, and always round
                shouldContain(
                    "sizing = Modifier.widthIn(max = SampleTheme.size.md).fillMaxWidth()" +
                        ".aspectRatio(1f),"
                )
            }
            component("Week")
                .shouldContain("state: WeekCalendarState = rememberWeekCalendarState()")
            with(component("Year")) {
                shouldContain("    onMonthClick: ((YearMonth) -> Unit)?,\n")
                shouldContain("minWidth = SampleTheme.size.monthTile,")
            }
            component("SampleCalendar").shouldContain("internal fun SampleCalendarCell(")

            generate.generateFiles()
            with(generate.generated("CalendarScreen")) {
                shouldContain("    yearsState: YearCalendarState,\n")
                shouldContain("    onDayClick: ((LocalDate) -> Unit)?,\n")
                shouldContain("        MonthYears(\n")
                shouldContain("text = year.toString(),")
                shouldContain("text = legend,")
                // The years scroll, so the screen doesn't
                shouldNotContain("verticalScroll")
            }
            generate
                .generated("PickADayScreen")
                .shouldContain(Regex("""\bMonth\(\n\s+state = monthState,\n"""))
            with(generate.samples()) {
                shouldContain("rememberYearCalendarState(startYear = Year(2026), ")
                shouldContain(
                    "listOf(\"M\", \"T\", \"W\", \"T\", \"F\", \"S\", \"S\")[day.ordinal]"
                )
                shouldContain("                3 -> DayState.Closed\n")
            }
        }
    }

    @Test
    fun `a calendar in a board as high as the window is drawn without its height 1`() {
        fun json(headingHeight: String): String =
            CalendarScreens.json()
                .replace(
                    Regex(
                        """(Pick a day \[\w+]", "type": "frame", "layout": "flex",\s+[^{}]*"layoutItemVSizing": )"auto""""
                    ),
                    "$1\"fix\"",
                )
                .replace(
                    "\"text\": \"Pick a day\",",
                    "\"text\": \"Pick a day\", \"layoutItemVSizing\": \"$headingHeight\",",
                )
        screensProject(components = "calendar-components", screens = { strict() }) { generate ->
            screensFile.writeText(json(headingHeight = "auto"))
            generateTask().generateFiles()
            generate.generateFiles()
            with(generate.generated("PickADayScreen")) {
                shouldContain(".verticalScroll(rememberScrollState())")
                // Compose can't ask it before it draws the days
                shouldNotContain("IntrinsicSize")
            }
        }
        screensProject(components = "calendar-components") { generate ->
            screensFile.writeText(json(headingHeight = "fill"))
            generateTask().generateFiles()
            generate.generateFiles()
            generate.screensReportFile
                .readText()
                .shouldContain(
                    "`month` has a calendar, whose height isn't known before it is drawn, and a " +
                        "layer beside it or inside it fills the height that is left"
                )
        }
    }

    @Test
    fun `the weekend of a month is as high as its board in the design 1`() {
        fun code(strokeColor: String): Pair<String, String> {
            var written: Pair<String, String> = "" to ""
            screensProject(components = "calendar-components") {
                val text = Regex("""\{\s*"name": "weekday",(?:[^{}]|\{[^{}]*\})*\}""")
                val json: String = componentsFile.readText()
                val days: List<MatchResult> = text.findAll(json).take(7).toList()
                fun half(day: MatchResult): String =
                    """
                    {
                      "name": "half", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                      "layoutItemHSizing": "fill", "layoutItemVSizing": "fix", "width": 50, "height": 48,
                      "fills": [{ "color": "#1c2b33", "opacity": 1 }],
                      "strokes": [{
                        "alignment": "center", "color": "#1c2b33", "opacity": 1, "style": "solid", "width": 1
                      }],
                      "appliedTokens": {
                        "fill": "color.ink", "strokeColor": "$strokeColor", "height": "size.md"
                      },
                      "children": [${day.value}]
                    }
                    """
                componentsFile.writeText(
                    json.replaceRange(
                        days[5].range.first..days[6].range.last,
                        half(days[5]) + "," + half(days[6]),
                    )
                )
                val components: PenpotGenerateTask = generateTask()
                components.generateFiles()
                val month: File =
                    components.kotlinDirectory.get().asFile.resolve("com/example/design/Month.kt")
                written =
                    (if (month.exists()) month.readText() else "") to
                        components.componentsReportFile.readText()
            }
            return written
        }
        code("color.ink")
            .first
            .shouldContain(
                "            height = SampleTheme.size.md,\n        ) { weekend, dayOfWeek ->"
            )
        code("color.surface").second.shouldContain("has a stroke of another color than its fill")
    }

    @Test
    fun `the months of a year are smaller only in the screens that draw them so 1`() {
        fun code(narrowSize: String, test: Project.(calendar: String, screen: String) -> Unit) {
            screensProject(components = "scaled-calendar-components") { generate ->
                screensFile.writeText(
                    CalendarScreens.json(narrowSize = narrowSize, wideSize = "default")
                )
                val components: PenpotGenerateTask = generateTask()
                components.generateFiles()
                generate.generateFiles()
                val folder: File =
                    components.kotlinDirectory.get().asFile.resolve("com/example/design")
                folder
                    .resolve("SampleCalendar.kt")
                    .readText()
                    .shouldContain("internal fun sampleCalendarScaledColumns(")
                // The size is only how the design draws them
                folder.resolve("Day.kt").readText().shouldNotContain("DaySize")
                test(folder.resolve("Month.kt").readText(), generate.generated("CalendarScreen"))
            }
        }
        code(narrowSize = "compact") { calendar, screen ->
            calendar.shouldContain("    minMonthWidth: Dp = SampleTheme.size.month,\n")
            calendar.shouldContain("                SampleCalendarScaled(\n")
            // The wide board has the same calendar
            Regex("minMonthWidth = SampleTheme.size.monthTile,")
                .findAll(screen)
                .count()
                .shouldBe(Regex("""\bMonthYears\(""").findAll(screen).count())
            screen.shouldContain("minMonthWidth = ")
        }
        code(narrowSize = "default") { _, screen -> screen.shouldNotContain("minMonthWidth") }
    }

    @Test
    fun `one month alone is smaller only in the screens that draw it so 1`() {
        fun code(pickSize: String, test: (calendar: String, screen: String) -> Unit) {
            screensProject(components = "scaled-calendar-components") { generate ->
                screensFile.writeText(CalendarScreens.json(pickSize = pickSize))
                val components: PenpotGenerateTask = generateTask()
                components.generateFiles()
                generate.generateFiles()
                val folder: File =
                    components.kotlinDirectory.get().asFile.resolve("com/example/design")
                test(folder.resolve("Month.kt").readText(), generate.generated("PickADayScreen"))
            }
        }
        code(pickSize = "compact") { calendar, screen ->
            calendar
                .substringAfter("public fun Month(")
                .substringBefore("\n) {")
                .shouldContain("    minMonthWidth: Dp = SampleTheme.size.month,\n")
            calendar.shouldContain("if (minMonthWidth < fullWidth) maxWidth else fullWidth")
            screen.shouldContain("minMonthWidth = SampleTheme.size.monthTile,")
        }
        code(pickSize = "default") { _, screen -> screen.shouldNotContain("minMonthWidth") }
    }

    @Test
    fun `the card of a calendar has the colors of the month that it draws 1`() {
        val months: List<String> = Month.entries.map { it.name.lowercase() }
        fun Project.monthColors(names: (String) -> List<String>) {
            fun color(name: String): String =
                """"$name": { "${'$'}type": "color", "${'$'}value": "#C8323C" }"""
            val folders: String = months.joinToString { month ->
                """"$month": { ${names(month).joinToString(transform = ::color)} }"""
            }
            tokensFile.writeFixture("screens/tokens.json")
            tokensFile.writeText(
                tokensFile
                    .readText()
                    .replaceFirst("\"color\": {", "\"color\": { \"month\": { $folders },")
            )
        }
        screensProject(components = "calendar-components") {
            componentsFile.writeText(
                componentsFile
                    .readText()
                    .replaceFirst(
                        "\"layoutItemMinW\": \"size.month\"",
                        "\"layoutItemMinW\": \"size.month\", \"fill\": \"color.month.june.card\"",
                    )
            )
            val components: PenpotGenerateTask = generateTask()
            monthColors { listOf("card", "title") }
            components.generateFiles()
            val code: String =
                components.kotlinDirectory
                    .get()
                    .asFile
                    .resolve("com/example/design/Month.kt")
                    .readText()
            with(code) {
                shouldContain(
                    "    monthColors: @Composable (YearMonth) -> SampleColorMonthItem = " +
                        "{ colorsOfMonth(it.month) },\n"
                )
                shouldContain("private fun colorsOfMonth(month: Month): SampleColorMonthItem {\n")
                Month.entries.forEach {
                    shouldContain("Month.$it -> SampleTheme.color.month.${it.name.lowercase()}\n")
                }
                shouldContain("{ monthColors(it).card }")
            }
            // Months with other tokens don't have one class
            monthColors { if (it == "may") listOf("card") else listOf("card", "title") }
            components.generateFiles()
            components.componentsReportFile
                .readText()
                .shouldContain("the folders of `color.month` don't have the same color tokens")
        }
    }

    @Test
    fun `a calendar without a view of its own is a violation 1`() {
        val views: String =
            "write `@calendar: month` or `@calendar: week` or `@calendar: year` or " +
                "`@calendar: months`"
        screensProject(components = "calendar-components", screens = { strict() }) { generate ->
            screensFile.writeText(CalendarScreens.json(years = "@calendar: day"))
            shouldThrow<GradleException> { generate.generateFiles() }.message.shouldContain(views)
            screensFile.writeText(CalendarScreens.json(years = "@calendar"))
            shouldThrow<GradleException> { generate.generateFiles() }.message.shouldContain(views)
        }
    }

    @Test
    fun `the items of a list go where the design links in the sample, and the screen says it 1`() {
        screensProject(fixture = "items", components = "items-components") { generate ->
            generateTask().generateFiles()
            generate.generateFiles()
            with(generate.samples()) {
                shouldContain("onClick = { navigate(PenpotScreenRoutes.ReportsScreen) },")
                shouldContain("onClick = { back() },")
                // The one without a link, and the one to a board that isn't a screen
                split("onClick = {},").size.shouldBe(3)
                shouldContain(
                    "PenpotScreenLink(from = PenpotScreenRoutes.HomeScreen, text = \"Reports\", " +
                        "to = PenpotScreenRoutes.ReportsScreen, widths = setOf(\"narrow\", \"wide\")),"
                )
            }
            // The report has the links of the items too, as the ones of the other clicks
            with(generate.screensReportFile.readText()) {
                shouldContain("the item `Reports` of `menu` → `Reports` ([narrow] [wide])")
                shouldContain("the item `Close` of `menu` → back ([narrow] [wide])")
            }
            with(generate.generated("HomeScreen")) {
                shouldContain(
                    "@param option draws an item, which has its own click. In the design, `Reports` " +
                        "goes to `Reports`, `Close` goes back, `Help` goes to `Help`."
                )
                // A copy of the screen marked in its name turns
                shouldContain(".spin()")
                shouldContain("private fun Modifier.spin(): Modifier")
            }
        }
    }

    @Test
    fun `the caller of a screen says if a checkbox or a switch is on 1`() {
        val auto = """"layoutItemHSizing": "auto", "layoutItemVSizing": "auto""""
        val row = """"type": "frame", "layout": "flex", "layoutFlexDir": "row", $auto"""
        fun properties(on: String): String = """"properties": { "checked": "$on" }"""
        fun mark(on: String): String =
            """{ "annotation": "", ${properties(on)}, "root": { "name": "mark", $row, "children": [${
                """{ "name": "label", "type": "text", "growType": "auto-width", $auto, "appliedTokens": { "fill": "color.${if (on == "yes") "danger" else "ink"}", "typography": "type.body" } }"""
            }] } }"""
        fun option(on: String): String =
            """{ "annotation": "@clickable: checkbox", ${properties(on)}, "root": { "name": "option", $row, "children": [
            { "name": "mark", $row, "component": "Inputs / mark", "componentKind": "component", "componentProperties": { "checked": "$on" } }] } }"""
        /** A copy of the screens, and a main of them. */
        fun copy(on: String, name: String): String {
            fun of(component: String): String =
                """"copy": { "component": "$component", "group": "Inputs", ${properties(on)} }"""
            return """{ "name": "$name", "type": "frame", ${of("Inputs / option")}, $auto, "children": [
                { "name": "mark", "type": "frame", ${of("Inputs / mark")}, $auto, "children": [
                { "name": "label", "type": "text", "text": "x" }] }] }"""
        }
        fun screen(width: String): String =
            """{ "file": "Sample screens", "screen": "Home", "width": "$width", "root": { "name": "Home [$width]", "type": "frame",
            "layout": "flex", "layoutFlexDir": "column", "layoutItemVSizing": "auto", "children": [${copy("yes", "remember")}, ${copy("no", "terms")}] } }"""
        screensProject(components = "items-components") { generate ->
            componentsFile.writeText(
                """{ "components": { "Inputs / mark": [${mark("yes")}, ${mark("no")}], "Inputs / option": [${option("yes")}, ${option("no")}] } }"""
            )
            screensFile.writeText(
                """{ "screens": [${screen("narrow")}, ${screen("wide")}],
                "components": { "Inputs / option": [${copy("yes", "option")}, ${copy("no", "option")}] } }"""
            )
            generateTask().generateFiles()
            generate.generateFiles()
            with(generate.generated("HomeScreen")) {
                shouldContain("    rememberChecked: Boolean,\n")
                shouldContain("    termsChecked: Boolean,\n")
                shouldContain(" * @param rememberChecked if `remember` is on.\n")
                shouldContain(
                    "checked = if (rememberChecked) OptionChecked.Yes else OptionChecked.No,"
                )
                // What is in it changes too, whatever the design draws
                shouldContain(
                    "checked = if (termsChecked) OptionChecked.Yes else OptionChecked.No,"
                )
                for (name: String in listOf("remember", "terms")) {
                    substringAfter("if (${name}Checked) {")
                        .substringBefore("} else {")
                        .shouldContain("checked = MarkChecked.Yes,")
                    substringAfter("if (${name}Checked) {")
                        .substringAfter("} else {")
                        .substringBefore("}")
                        .shouldContain("checked = MarkChecked.No,")
                }
            }
            with(generate.samples()) {
                shouldContain("rememberChecked = true,")
                shouldContain("termsChecked = false,")
            }
        }
    }

    @Test
    fun `a screen under construction draws its navigation and the notice 1`() {
        underConstructionProject(strict = true) { generate ->
            // The file has all of it, and the screen nothing of what it omits, whatever it is
            screensFile.readText().shouldContain("\"name\": \"shape\"")
            generateTask().generateFiles()
            generate.generateFiles()
            with(generate.generated("TripsScreen")) {
                shouldNotContain("card")
                shouldNotContain("shape")
                shouldContain(
                    " * Under construction in `[narrow]` and `[wide]`: only its navigation is drawn, with a notice.\n"
                )
                shouldContain("            Header(\n")
                shouldContain("                Sidebar(\n")
                shouldContain("board = NoticeBoard.Narrow,")
                shouldContain("board = NoticeBoard.Wide,")
                // The texts of the notice are its own, and each screen that they go to is a click
                shouldContain("title = \"Under construction\",")
                shouldNotContain("title: String")
                shouldContain(
                    "    backLabel: String,\n" +
                        "    onBackClick: (() -> Unit)?,\n" +
                        "    onTripDetailClick: (() -> Unit)?,\n" +
                        "    onShareClick: (() -> Unit)?,\n"
                )
                shouldContain("label = \"Trip - Detail\",\n")
                shouldContain("onClick = onTripDetailClick,\n")
                // In the center of the room next to the sidebar
                shouldContain(
                    """
                    |                Column(
                    |                    modifier = Modifier
                    |                        .weight(1f)
                    |                        .fillMaxHeight(),
                    |                    verticalArrangement = Arrangement.Center,
                    |                    horizontalAlignment = Alignment.CenterHorizontally,
                    |                ) {
                    |                    Notice(
                    """
                        .trimMargin()
                )
            }
            // Its content goes nowhere, so the notice has no buttons nor their caption
            with(generate.generated("ShareOverlay")) {
                shouldContain("board = NoticeBoard.Dialog,")
                shouldContain("board = NoticeBoard.Narrow,")
                split("showDestinations = false,").size.shouldBe(3)
                shouldNotContain("label = \"Share\"")
            }
            generate.generated("TripDetailScreen").shouldNotContain("nder construction")
        }
    }

    @Test
    fun `the screens under construction are linked and have no references 1`() {
        underConstructionProject(strict = true) { generate ->
            generate.generateFiles()
            with(generate.samples()) {
                shouldContain(
                    "tripsScreenSample: PenpotScreenSample =\n    PenpotScreenSample(listOf(\"narrow\", \"wide\"), mapOf())"
                )
                shouldContain("reference = \"narrow/TripDetailScreen.png\"")
                shouldNotContain("TripsScreen.png")
                shouldContain(
                    "action = actions.onTripDetailClick) { navigate(PenpotScreenRoutes.TripDetailScreen) }"
                )
                shouldContain(
                    "action = actions.onShareClick) { navigate(PenpotScreenRoutes.ShareOverlay) }"
                )
                shouldContain("onClick = { navigate(PenpotScreenRoutes.TripsScreen) },")
            }
            generate.screensReportFile
                .readText()
                .shouldContain(
                    """
                    |Under construction: 4
                    |  - Share (dialog) [wide]
                    |  - Share (sheet) [narrow]
                    |  - Trips [narrow]
                    |  - Trips [wide]
                    """
                        .trimMargin()
                )
        }
    }

    @Test
    fun `a board under construction leaves the one of the other width as it is 1`() {
        val screens: String =
            UnderConstructionFiles.screens()
                .replace(
                    "\"name\": \"Trip - Detail [wide]\"",
                    "\"name\": \"Trip - Detail [wide] @under-construction\"",
                )
        underConstructionProject(screens = screens, strict = true) { generate ->
            generate.generateFiles()
            with(generate.generated("TripDetailScreen")) {
                shouldContain(" * Under construction in `[wide]`: ")
                split("Notice(").size.shouldBe(2)
            }
            with(generate.samples()) {
                shouldContain("reference = \"narrow/TripDetailScreen.png\"")
                shouldNotContain("reference = \"wide/TripDetailScreen.png\"")
            }
        }
    }

    @Test
    fun `a screen under construction goes back with a button if its navigation doesn't 1`() {
        val screens: String =
            UnderConstructionFiles.screens().replace("\"header @navigation\"", "\"header\"")
        underConstructionProject(screens = screens, strict = true) { generate ->
            generate.generateFiles()
            with(generate.generated("TripsScreen")) {
                shouldNotContain("Header(")
                shouldContain("of the button of the notice that goes back.")
                shouldContain("onBackClick")
            }
            with(generate.screensReportFile.readText()) {
                shouldContain("→ back ([narrow]")
                shouldNotContain("only what it omits goes back")
            }
        }
    }

    /** The screens under construction, whose overlay is a panel. */
    private val panelScreens: String =
        UnderConstructionFiles.screens()
            .replace("Share (dialog)", "Share (panel)")
            .replace("Share (sheet)", "Share (panel)")
            .replace(
                "\"name\": \"Share (panel) [wide] @under-construction @entry\",",
                "\"name\": \"Share (panel) [wide] @under-construction @entry @title: Compartir\", " +
                    "\"appliedTokens\": {\"width\": \"size.panel\"},",
            )

    @Test
    fun `a panel under construction has its navigation and the notice 1`() {
        underConstructionProject(screens = panelScreens, strict = true) { generate ->
            generate.generateFiles()
            with(generate.generated("ShareOverlay")) {
                shouldContain(
                    " * Under construction in `[narrow]` and `[wide]`: only its navigation is drawn"
                )
                shouldContain("    onBackClick: (() -> Unit)?,\n")
                shouldContain(".width(SampleTheme.size.panel)\n            .fillMaxHeight(),")
                split("            Header(").size.shouldBe(3)
                split("board = NoticeBoard.Narrow,").size.shouldBe(3)
                split(".weight(1f),").size.shouldBe(3)
            }
            generate.generated("TripsScreen").split("label = \"Compartir\",\n").size.shouldBe(3)
            generate
                .generated("PenpotScreenMotion")
                .shouldContain("    Panel(Alignment.CenterEnd),")
            with(generate.samples()) {
                shouldContain(
                    "action = actions.onShareClick) { navigate(PenpotScreenRoutes.ShareOverlay) }"
                )
            }
        }
    }

    /** The screens under construction, with [marks] after the names of these boards. */
    private fun titledScreens(vararg marks: Pair<String, String>): String =
        marks.fold(UnderConstructionFiles.screens()) { screens, (board, mark) ->
            val name = "\"name\": \"$board"
            screens.shouldContain(name)
            screens.replace(name, "$name $mark")
        }

    @Test
    fun `the buttons of the notice say the titles of the screens 1`() {
        fun files(screens: String): Map<String, String> {
            val files: MutableMap<String, String> = mutableMapOf()
            underConstructionProject(screens = screens, strict = true) { generate ->
                generate.generateFiles()
                val dir: File = generate.kotlinDirectory.get().asFile
                files +=
                    dir.walk().filter(File::isFile).associate {
                        it.relativeTo(dir).invariantSeparatorsPath to it.readText()
                    }
            }
            return files
        }
        // One board is enough, whatever the order of its marks, also of a finished screen
        val titled: Map<String, String> =
            files(
                titledScreens(
                    "Trip - Detail [narrow]" to "@title: Ficha del viaje: año y más",
                    "Share (dialog) [wide]" to "@title: Compartir",
                    "Share (sheet) [narrow] @under-construction" to "@title: Compartir",
                )
            )
        with(titled.entries.single { it.key.endsWith("/TripsScreen.kt") }.value) {
            split("label = \"Ficha del viaje: año y más\",").size.shouldBe(3)
            split("label = \"Compartir\",").size.shouldBe(3)
            shouldContain("    onTripDetailClick: (() -> Unit)?,\n")
            shouldContain("    onShareClick: (() -> Unit)?,\n")
        }
        // Only the texts of the buttons are others, in the notice and in the links that click them
        titled
            .mapValues { (_, code) ->
                code
                    .replace("label = \"Ficha del viaje: año y más\"", "label = \"Trip - Detail\"")
                    .replace("text = \"Ficha del viaje: año y más\"", "text = \"Trip - Detail\"")
                    .replace("label = \"Compartir\"", "label = \"Share\"")
                    .replace("text = \"Compartir\"", "text = \"Share\"")
            }
            .shouldBe(files(UnderConstructionFiles.screens()))
    }

    @Test
    fun `a screen with two titles or an empty one is a violation 1`() {
        fun violation(screens: String, message: String) {
            underConstructionProject(screens = screens, strict = true) { generate ->
                shouldThrow<GradleException> { generate.generateFiles() }
                    .message
                    .orEmpty()
                    .shouldContain(message)
            }
        }
        violation(
            screens =
                titledScreens(
                    "Share (dialog) [wide]" to "@title: Compartir",
                    "Share (sheet) [narrow]" to "@title: Enviar",
                ),
            message = "and a screen has one title: write the same one, or keep one",
        )
        violation(
            screens = titledScreens("Trips [wide]" to "@title:"),
            message = "Trips [wide]: the name of the screen has `@title` without a text",
        )
    }

    @Test
    fun `a screen without the mark is generated and checked whole 1`() {
        underConstructionProject(screens = UnderConstructionFiles.screens(mark = "")) { generate ->
            generate.generateFiles()
            generate.screensReportFile.readText().run {
                shouldNotContain("Under construction")
                shouldContain("`content`")
            }
            generate.kotlinDirectory.get().asFile.walk().filter(File::isFile).forEach {
                it.readText().shouldNotContain("nder construction")
            }
        }
    }

    @Test
    fun `the notice of the screens under construction is one component 1`() {
        fun violation(library: String, message: String) {
            underConstructionProject(library = library, strict = true) { generate ->
                shouldThrow<GradleException> { generate.generateFiles() }
                    .message
                    .orEmpty()
                    .shouldContain(message)
            }
        }
        violation(
            library = UnderConstructionFiles.library(noticeMark = ""),
            message =
                "there are screens marked as `@under-construction`, and no component is their " +
                    "notice: write `@under-construction` in the annotation of the main of one",
        )
        violation(
            library =
                UnderConstructionFiles.library()
                    .replace(
                        "\"annotation\": \"@navigation\"",
                        "\"annotation\": \"@navigation\\n@under-construction\"",
                    ),
            message =
                "`Feedback / notice` and `Navigation / sidebar` are marked as " +
                    "`@under-construction`, and the notice of the screens under construction is " +
                    "one component: keep the mark in one",
        )
        violation(
            library = UnderConstructionFiles.library().replace("\"destinations[]\"", "\"list\""),
            message = "it has no board `destinations[]`: add it",
        )
        violation(
            library = UnderConstructionFiles.library().replace("\"@clickable: button\"", "\"\""),
            message = "the copy in `destinations[]` of `Feedback / notice` isn't clicked",
        )
    }

    @Test
    fun `the boards of the screens are in several files of each width with links between them 1`() {
        fun files(sources: List<PenpotScreensExtractor.Source>): Map<String, String> {
            val files: MutableMap<String, String> = mutableMapOf()
            underConstructionProject(sources = sources, strict = true) { generate ->
                generate.generateFiles()
                val dir: File = generate.kotlinDirectory.get().asFile
                files +=
                    dir.walk().filter(File::isFile).associate {
                        it.relativeTo(dir).invariantSeparatorsPath to it.readText()
                    }
            }
            return files
        }
        fun source(name: String, width: String?, isIn: (String) -> Boolean) =
            PenpotScreensExtractor.Source(
                json = UnderConstructionFiles.linked(name, isIn),
                app = "shop",
                width = width,
            )
        fun split(width: String): List<PenpotScreensExtractor.Source> =
            listOf(
                source("Trips $width", width) { it.startsWith("Trips [$width]") },
                source("Other $width", width) { "[$width]" in it && !it.startsWith("Trips") },
            )
        val one = PenpotScreensExtractor.Source(UnderConstructionFiles.screens(), app = "shop")
        val expected: Map<String, String> = files(listOf(one))
        // The files of a width
        files(split("wide") + split("narrow")).shouldBe(expected)
        // The files of a flow, with both widths
        files(
                listOf(
                    source("Trips", width = null) { it.startsWith("Trips [") },
                    source("Other", width = null) { !it.startsWith("Trips [") },
                )
            )
            .shouldBe(expected)
    }

    /** A project with the files of [UnderConstructionFiles], as the update tasks leave them. */
    private fun underConstructionProject(
        library: String = UnderConstructionFiles.library(),
        screens: String = UnderConstructionFiles.screens(),
        sources: List<PenpotScreensExtractor.Source> =
            listOf(PenpotScreensExtractor.Source(screens)),
        strict: Boolean = false,
        test: Project.(PenpotGenerateTask) -> Unit,
    ) {
        screensProject(screens = { if (strict) strict() }) { generate ->
            tokensFile.writeText(UnderConstructionFiles.tokens)
            componentsFile.writeText(PenpotComponents.extract(library))
            screensFile.writeText(
                PenpotScreensExtractor.extract(
                    screenFiles = sources,
                    libraryFile = library,
                    image = { id -> id.encodeToByteArray() },
                )
            )
            test(generate)
        }
    }

    private fun screensProject(
        fixture: String = "basic",
        components: String = "components",
        screens: PenpotExtension.Screens.() -> Unit = {},
        penpot: PenpotExtension.() -> Unit = {},
        beforeEvaluate: Project.() -> Unit = {},
        test: Project.(PenpotGenerateTask) -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.javiersc.penpot")
            extensions.getByType<KotlinMultiplatformExtension>().jvm()
            extensions.getByType<PenpotExtension>().apply {
                fileId(SampleFileId)
                packageName("com.example.design")
                name("Sample")
                screens { it.screens() }
                penpot()
            }
            beforeEvaluate()
            evaluate()
            tokensFile.writeFixture("screens/tokens.json")
            componentsFile.writeFixture("screens/$components.json")
            screensFile.writeFixture("screens/$fixture.json")
            test(generateTask())
        }
    }

    /**
     * The code of the samples of the screens, which is in a file for each one and the common one.
     */
    private fun PenpotGenerateTask.samples(): String =
        kotlinDirectory
            .get()
            .asFile
            .resolve("com/example/design")
            .listFiles()
            .orEmpty()
            .filter { it.name.endsWith("Sample.kt") || it.name == "PenpotScreenSamples.kt" }
            .joinToString("\n") { it.readText() }

    private fun Project.commonMainKotlinDirs(): Set<File> =
        extensions
            .getByType<KotlinMultiplatformExtension>()
            .sourceSets
            .getByName("commonMain")
            .kotlin
            .srcDirs
}
