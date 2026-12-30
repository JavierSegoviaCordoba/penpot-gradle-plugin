package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Every link of the prototype is a click of the code, and nothing hidden is a parameter. */
internal class PenpotScreenClicksTest {

    private val label: PenpotComponentParameter =
        ScreenFixture.parameter("label", "String", PenpotParameterContent.Text("label"))

    private val tag: Pair<String, PenpotComponentApi> = ScreenFixture.api("Inputs / tag", label)

    private val field: Pair<String, PenpotComponentApi> =
        ScreenFixture.api(
            "Inputs / search",
            ScreenFixture.parameter("value", "String", PenpotParameterContent.FieldText("value")),
            ScreenFixture.parameter(
                name = "onValueChange",
                type = "(String) -> Unit",
                content = PenpotParameterContent.Callback,
                kind = PenpotComponentParameter.Kind.Click,
            ),
            says = PenpotFacts(PenpotFact.Field(PenpotTextField.Search)),
        )

    private val results: String =
        ScreenFixture.screens(
            "Results",
            ScreenFixture.copy("found", "Inputs / tag", ScreenFixture.text("label", "Two orders")),
        )

    private fun home(vararg layers: String): PenpotGeneratedScreens =
        ScreenFixture.generate(
            ScreenFixture.screens("Home", *layers) + "," + results,
            tag,
            field,
        )

    private fun PenpotGeneratedScreens.links(): String =
        files.getValue("HomeScreenSample.kt").substringAfter("private fun HomeScreenSample(")

    @Test
    fun `a copy with a link is clicked though its component is not 1`() {
        val copy: String =
            ScreenFixture.copy(
                "total",
                "Inputs / tag",
                ScreenFixture.text("label", "Total"),
                more = ScreenFixture.link("Results"),
            )
        val generated: PenpotGeneratedScreens = home(copy)
        generated.drawingViolations.shouldBeEmpty()
        generated.mismatches.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("onClick: () -> Unit,")
            shouldContain("Modifier.clickable(")
            shouldContain("onClick = onClick)")
        }
        generated.links().shouldContain("navigate(PenpotScreenRoutes.ResultsScreen)")
    }

    @Test
    fun `a copy that isn't clicked has no click, nor a parameter for it 1`() {
        val button: Pair<String, PenpotComponentApi> =
            ScreenFixture.api(
                "Actions / button",
                label,
                ScreenFixture.parameter(
                    name = "onClick",
                    type = "(() -> Unit)?",
                    content = PenpotParameterContent.Callback,
                    kind = PenpotComponentParameter.Kind.Click,
                ),
                says = PenpotFacts(PenpotFact.Click()),
            )
        fun generated(more: String): PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.copy(
                        "save",
                        "Actions / button",
                        ScreenFixture.text("label", "Save"),
                        more = more,
                        says = PenpotFacts(PenpotFact.Click()),
                    ),
                ),
                button,
            )
        generated(""", ${says(PenpotDestination.Action())}""")
            .files
            .getValue("HomeScreen.kt")
            .shouldContain("onClick: (() -> Unit)?,")
        generated(""", ${says(PenpotFact.NotClicked)}""").run {
            drawingViolations.shouldBeEmpty()
            mismatches.shouldBeEmpty()
            files.getValue("HomeScreen.kt").shouldContain("onClick = null")
            files.getValue("HomeScreen.kt").shouldNotContain("onClick: (() -> Unit)?")
        }
    }

    @Test
    fun `a board with a link is clicked and one without it is not 1`() {
        fun row(more: String): String =
            ScreenFixture.row(
                "summary",
                ScreenFixture.copy("tag", "Inputs / tag", ScreenFixture.text("label", "Total")),
                more = more,
            )
        val generated: PenpotGeneratedScreens = home(row(ScreenFixture.link("Results")))
        generated.drawingViolations.shouldBeEmpty()
        generated.mismatches.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").shouldContain("onClick: () -> Unit,")
        generated.links().shouldContain("navigate(PenpotScreenRoutes.ResultsScreen)")
        home(row("")).files.getValue("HomeScreen.kt").shouldNotContain("Click")
    }

    @Test
    fun `a field with a link opens its screen and is not written in 1`() {
        fun search(more: String): String =
            ScreenFixture.copy(
                "search",
                "Inputs / search",
                ScreenFixture.text("value", "Oslo"),
                more = more,
            )
        val generated: PenpotGeneratedScreens = home(search(ScreenFixture.link("Results")))
        generated.drawingViolations.shouldBeEmpty()
        generated.mismatches.shouldBeEmpty()
        generated.files
            .getValue("HomeScreen.kt")
            .shouldContain(".sampleClickOver(onClick = onClick)")
        generated.links().shouldContain("navigate(PenpotScreenRoutes.ResultsScreen)")
        generated.notes.shouldBe(
            mapOf(
                PenpotScreenNotes.FieldLinks to
                    listOf("Home [narrow]: `search`", "Home [wide]: `search`")
            )
        )
        // Without it the field is written in
        home(search("")).files.getValue("HomeScreen.kt").run {
            shouldContain("onValueChange = onValueChange,")
            shouldNotContain("ClickOver")
        }
    }

    @Test
    fun `boards with one name and links to two screens are a violation 1`() {
        fun row(screen: String): String =
            ScreenFixture.row(
                "summary",
                ScreenFixture.copy("tag", "Inputs / tag", ScreenFixture.text("label", "Total")),
                more = ScreenFixture.link(screen),
            )
        home(row("Results"), row("Home"))
            .drawingViolations
            .map { it.rule }
            .distinct()
            .shouldContainExactly(PenpotScreenRule.Names)
    }

    @Test
    fun `a color given to one of two layers with one name is a fault and not lost 1`() {
        fun text(color: String, isChanged: Boolean = false): String =
            ScreenFixture.text(
                "line",
                "Total",
                more =
                    """, "appliedTokens": { "fill": "color.$color" }""" +
                        if (isChanged) """, "changed": ["fill-group"]""" else "",
            )
        fun faults(first: String, second: String): List<String> {
            val main: String =
                ScreenFixture.row("total", text("ink"), ScreenFixture.row("more", text("ink")))
            val copy: String =
                ScreenFixture.copy(
                    "total",
                    "Cards / total",
                    first,
                    ScreenFixture.row("more", second),
                )
            val (name: String, api: PenpotComponentApi) =
                ScreenFixture.api(
                    "Cards / total",
                    ScreenFixture.parameter(
                        name = "lineColor",
                        type = "Color?",
                        content = PenpotParameterContent.LayerStyle("line", PenpotLayerStyle.Color),
                        hasDefault = true,
                        kind = PenpotComponentParameter.Kind.Style,
                    ),
                )
            return PenpotScreensGenerator(
                    screens =
                        parsed(
                            """
                        {
                          "screens": [${ScreenFixture.screens("Home", copy)}],
                          "components": { "Cards / total": [{ "properties": {}, "root": $main }] },
                          "images": {}
                        }
                        """
                        ),
                    tokensJson =
                        """
                        {
                          "base": {
                            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
                            "color": {
                              "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" },
                              "accent": { "${'$'}type": "color", "${'$'}value": "#C8323C" }
                            }
                          }
                        }
                        """,
                    apis = mapOf(name to api),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
                .mismatches
                .filter { it.rule == PenpotScreenRule.Names }
                .map { it.message }
                .distinct()
        }
        val accent: String = text("accent", isChanged = true)
        faults(text("ink"), accent)
            .single()
            .shouldContain("it changes the color of a layer `line` of `Cards / total`")
        faults(accent, accent).shouldBeEmpty()
        faults(text("ink"), text("ink")).shouldBeEmpty()
    }

    @Test
    fun `the texts of a hidden board of a copy are not parameters of the screen 1`() {
        val row: Pair<String, PenpotComponentApi> =
            ScreenFixture.api(
                "Lists / row",
                ScreenFixture.parameter("title", "String", PenpotParameterContent.Text("title")),
                ScreenFixture.parameter("from", "String", PenpotParameterContent.Text("from")),
                ScreenFixture.parameter("note", "String?", PenpotParameterContent.Text("note")),
                ScreenFixture.parameter(
                    name = "chip",
                    type = "@Composable (color: Color, shape: Shape) -> Unit",
                    content = PenpotParameterContent.Slot("chip", takes = listOf("color", "shape")),
                    kind = PenpotComponentParameter.Kind.Slot,
                ),
                ScreenFixture.parameter(
                    name = "showFlow",
                    type = "Boolean",
                    content = PenpotParameterContent.Shown("flow"),
                    hasDefault = true,
                    kind = PenpotComponentParameter.Kind.OptionalLayer,
                ),
            )
        fun copy(isHidden: Boolean): String {
            val flow: String =
                ScreenFixture.row(
                    "flow",
                    ScreenFixture.text("from", "Oslo"),
                    ScreenFixture.text("note", "Late"),
                    ScreenFixture.copy("chip", "Inputs / tag", ScreenFixture.text("label", "New")),
                    more = """, "hidden": $isHidden""",
                )
            return ScreenFixture.copy(
                "trip",
                "Lists / row",
                ScreenFixture.text("title", "Trip"),
                flow,
            )
        }
        fun code(isHidden: Boolean): String =
            ScreenFixture.generate(ScreenFixture.screens("Home", copy(isHidden)), tag, row)
                .also {
                    it.drawingViolations.shouldBeEmpty()
                    // The app can't show them later, so the check says it
                    it.notes[PenpotScreenNotes.HiddenTexts]
                        .orEmpty()
                        .filter { place -> "wide" in place }
                        .shouldBe(
                            if (isHidden)
                                listOf("Home [wide]: `trip › from`", "Home [wide]: `trip › note`")
                            else emptyList()
                        )
                }
                .files
                .getValue("HomeScreen.kt")
        code(isHidden = true).run {
            shouldContain("title = title,")
            shouldContain("from = \"\",")
            shouldContain("note = null,")
            shouldContain("chip = { _, _ -> },")
            shouldContain("showFlow = false,")
            shouldNotContain("from: String")
            shouldNotContain("label: String")
        }
        code(isHidden = false).run {
            shouldContain("from = from,")
            shouldContain("showFlow = true,")
        }
    }
}
