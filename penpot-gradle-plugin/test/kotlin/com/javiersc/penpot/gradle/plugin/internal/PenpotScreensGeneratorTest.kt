package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.apis
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.board
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.button
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.buttonApis
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.click
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.closeOverlay
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.generate
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.generateWith
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.hugs
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.menu
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.navigate
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.openOverlay
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.panel
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.panelWidth
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.screens
import com.javiersc.penpot.gradle.plugin.internal.ScreensGeneratorFixture.tokens
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.bar
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.barApi
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.bars
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.buttonMain
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.chips
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.day
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.dayApis
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.fixedCopy
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.hero
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.home
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.inset
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.layoutTokens
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.menu
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.menuRow
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.picture
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.pinned
import com.javiersc.penpot.gradle.plugin.internal.ScreensLayoutFixture.text
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

internal class PenpotScreensGeneratorTest {

    @Test
    fun `the value of a code is the characters of its filled cells 1`() {
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens = parsed(screens),
                    tokensJson = tokens,
                    apis = apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        // The screen is only narrow, but it is still generated
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            // Neither the cursor of the active cell nor the blank empty ones are written
            shouldContain("value = \"48\",")
            shouldNotContain("\"48|")
            shouldNotContain("\"48 ")
        }
        generated.files.getValue("VerifyScreen.kt").shouldContain("value = value,")
    }

    @Test
    fun `copies with the same name in a board are numbered and told 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                *home(button("Inputs / button", "Save") + "," + button("Inputs / button", "Cancel"))
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            shouldContain("buttonLabel = \"Save\",")
            shouldContain("button2Label = \"Cancel\",")
        }
        // The design doesn't say these names, so the check says them
        generated.warnings.shouldContain(
            "Home [wide]: 2 layers are named `button`, so their parameters are numbered in their order, as `button` and `button 2`: name each layer after what it is to choose their names"
        )
    }

    @Test
    fun `a screen with more texts than a function takes is a violation and not a crash 1`() {
        fun buttons(count: Int): Array<String> =
            home((1..count).joinToString { button("button $it", "Text $it") })
        generate(*buttons(100)).drawingViolations.shouldBe(emptyList())
        val generated: PenpotGeneratedScreens = generate(*buttons(230))
        generated.drawingViolations
            .map { it.rule }
            .distinct()
            .shouldContainExactly(PenpotScreenRule.Unsupported)
        generated.drawingViolations.first().message.shouldContain("name the board around")
    }

    @Test
    fun `copies named apart are parameters of their own 1`() {
        val generated: PenpotGeneratedScreens =
            generate(*home(button("save", "Save") + "," + button("cancel", "Cancel")))
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            shouldContain("saveLabel = \"Save\",")
            shouldContain("cancelLabel = \"Cancel\",")
        }
    }

    @Test
    fun `copies with the same name in other boards have the names of their boards 1`() {
        val section: (String) -> String = { label ->
            """
            {
              "name": "section", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "children": [${button("Inputs / button", label)}]
            }
            """
        }
        val generated: PenpotGeneratedScreens =
            generate(
                *home(section("Save") + "," + section("Cancel").replace("\"section\"", "\"other\""))
            )
        generated.drawingViolations.shouldBe(emptyList())
        generated.warnings.none { "numbered" in it }.shouldBe(true)
        with(generated.samples()) {
            shouldContain("sectionButtonLabel = \"Save\",")
            shouldContain("otherButtonLabel = \"Cancel\",")
        }
    }

    @Test
    fun `a text that a copy hides is null if its component takes null 1`() {
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(button("save", "Save", hidden = true)).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis =
                        buttonApis.mapValues { (_, api) ->
                            api.copy(
                                parameters =
                                    api.parameters.map {
                                        if (it.name == "label") it.copy(type = "String?") else it
                                    }
                            )
                        },
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        generated.files.getValue("HomeScreen.kt").shouldContain("label = null,")
    }

    @Test
    fun `the message of a field drawn with an error is only its error 1`() {
        fun code(state: String): String {
            val field: String =
                ScreenFixture.copy(
                        "kind",
                        "Inputs / field",
                        ScreenFixture.text("supporting", "Choose a kind"),
                    )
                    .replace(
                        "\"group\": \"Inputs\"",
                        "\"group\": \"Inputs\", \"properties\": { \"state\": \"$state\" }",
                    )
            val (name: String, api: PenpotComponentApi) =
                ScreenFixture.api(
                    "Inputs / field",
                    ScreenFixture.parameter(
                        "supporting",
                        "String?",
                        PenpotParameterContent.Text("supporting"),
                        hasDefault = true,
                    ),
                    ScreenFixture.parameter(
                        "error",
                        "String?",
                        PenpotParameterContent.Error("supporting"),
                        hasDefault = true,
                    ),
                )
            val states =
                PenpotComponentStates(
                    values = mapOf("state" to mapOf("error" to "default")),
                    error = "state" to "error",
                    scaled = null,
                )
            val generated: PenpotGeneratedScreens =
                ScreenFixture.generate(
                    ScreenFixture.screens("Home", field),
                    name to api.copy(states = states),
                )
            generated.drawingViolations.shouldBe(emptyList())
            return generated.files.getValue("HomeScreen.kt")
        }
        with(code("error")) {
            shouldContain("error = error,")
            shouldNotContain("supporting =")
        }
        code("default").shouldContain("supporting =")
    }

    @Test
    fun `the text of a field that a copy hides is empty 1`() {
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(button("name", "Ana", hidden = true)).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis =
                        buttonApis.mapValues { (_, api) ->
                            api.copy(
                                parameters =
                                    api.parameters.map {
                                        if (it.name == "label")
                                            it.copy(
                                                content = PenpotParameterContent.FieldText("label")
                                            )
                                        else it
                                    }
                            )
                        },
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        generated.files.values.joinToString().shouldContain("label = \"\",")
    }

    @Test
    fun `a text that a copy hides and its component always draws is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            generate(*home(button("save", "Save", hidden = true)))
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`save` hides `label`, which `Inputs / button` always draws: show it"
            )
    }

    @Test
    fun `the samples have the boards of their references 1`() {
        val statusBar: String =
            """
            {
              "name": "System / status-bar", "type": "frame", "width": 390, "height": 62,
              "layoutItemHSizing": "fill", "layoutItemVSizing": "fix",
              "copy": { "component": "System / status-bar", ${says(PenpotFact.SystemBar(PenpotSystemBar.Status))} }
            },
            """
        val narrow: String =
            board("Home", "narrow", "Next", navigate("Home"))
                .replace("""[narrow]",""", """[narrow]", "width": 390, "height": 843.99,""")
                .replaceFirst(""""children": [{""", """"children": [$statusBar{""")
        val wide: String =
            board("Home", "wide", "Next", navigate("Home"))
                .replace("""[wide]",""", """[wide]", "width": 1440, "height": 1024,""")
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [$narrow, $wide], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = buttonApis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                    referenceScales = mapOf("narrow" to 3.0, "wide" to 1.0),
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            shouldContain(
                """"narrow" to PenpotScreenBoard(width = 1170, height = 2532, scale = 3.0f, """ +
                    """statusBar = 62, navigationBar = 0, reference = "narrow/HomeScreen.png")"""
            )
            shouldContain(
                """"wide" to PenpotScreenBoard(width = 1440, height = 1024, scale = 1.0f, """ +
                    """statusBar = 0, navigationBar = 0, reference = "wide/HomeScreen.png"))) """ +
                    """{ HomeScreenSample(it) }"""
            )
            shouldContain("internal val PenpotScreenMask: Color = Color(0xFFFF00FF)")
            shouldContain("internal fun PenpotScreenReference(")
            shouldContain("import androidx.compose.ui.platform.LocalDensity\n")
        }
    }

    @Test
    fun `the clicks of the samples go where the prototype links 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Home", "narrow", "Next", navigate("Settings")),
                board("Home", "wide", "Next", navigate("Settings")),
                board("Settings", "narrow", "Back", """{ "action": "back" }"""),
                board("Settings", "wide", "Back", """{ "action": "back" }"""),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            // A linked click runs its action, true by default, before it goes where it links
            shouldContain(
                "val onClick: () -> Unit = rememberPenpotLink(action = actions.onClick) { navigate(PenpotScreenRoutes.SettingsScreen) }"
            )
            shouldContain(
                "val onClick: () -> Unit = rememberPenpotLink(action = actions.onClick) { back() }"
            )
            shouldContain("        onClick = onClick,\n")
            shouldContain("internal class HomeScreenActions(")
            shouldContain("internal class SettingsScreenActions(")
            shouldContain("    val onClick: suspend () -> Boolean = { true },\n")
            shouldContain("internal class PenpotScreensActions {\n")
            shouldContain("    var homeScreen: HomeScreenActions = HomeScreenActions()\n")
            shouldContain(
                "    actions: PenpotScreensActions = remember { PenpotScreensActions() },\n"
            )
            shouldContain("homeScreen(navController, actions.homeScreen)")
            shouldContain("    actions: HomeScreenActions = HomeScreenActions(),\n")
            shouldContain("internal fun rememberPenpotLink(")
            shouldContain("scope.launch(start = CoroutineStart.UNDISPATCHED)")
            shouldContain("const val HomeScreen: String = \"HomeScreen\"")
            shouldContain("penpotScreen(route = PenpotScreenRoutes.SettingsScreen) {")
            shouldContain(
                "PenpotScreenLink(from = PenpotScreenRoutes.HomeScreen, text = \"Next\", to = PenpotScreenRoutes.SettingsScreen, widths = setOf(\"narrow\", \"wide\")),"
            )
            shouldContain(
                "PenpotScreenLink(from = PenpotScreenRoutes.SettingsScreen, text = \"Back\", to = null, widths = setOf(\"narrow\", \"wide\")),"
            )
            shouldContain("internal fun PenpotScreensNavigation(")
            shouldContain("screens: NavGraphBuilder.(NavHostController) -> Unit = {},")
            shouldContain("        screens(navController)\n    }")
        }
        // A file for each screen, so none is too large for the JVM
        generated.files.getValue("HomeScreenSample.kt").shouldContain("fun HomeScreenSample(")
        generated.files
            .getValue("SettingsScreenSample.kt")
            .shouldContain("fun SettingsScreenSample(")
        // A click stays a callback of the screen
        generated.files.getValue("HomeScreen.kt").shouldContain("onClick: () -> Unit,")
        generated.links.shouldContainExactly(
            "Home: `next` → `Settings` ([narrow] [wide])",
            "Settings: `next` → back ([narrow] [wide])",
        )
        generated.mismatches.shouldBeEmpty()
    }

    @Test
    fun `the click of a layer that only a variant has goes where the prototype links 1`() {
        val type: PenpotComponentParameter =
            PenpotComponentParameter(
                name = "type",
                type = "BarType",
                kind = PenpotComponentParameter.Kind.Variant,
                content = PenpotParameterContent.Variant("type"),
                doc = "the `type` variant, with what only its variants have.",
                hasDefault = false,
            )
        val sealed =
            PenpotComponentSealed(
                type = "BarType",
                values =
                    mapOf(
                        "child" to
                            PenpotComponentSealedValue(
                                type = "BarType.Child",
                                parameters =
                                    listOf(
                                        click(
                                            "onBackClick",
                                            PenpotParameterContent.LayerClick("back"),
                                        )
                                    ),
                                variants = emptyMap(),
                            ),
                        "root" to
                            PenpotComponentSealedValue("BarType.Root", emptyList(), emptyMap()),
                    ),
            )
        val generated: PenpotGeneratedScreens =
            bars(
                barApi(listOf(type), mapOf("type" to sealed)),
                """{ "name": "back", "type": "frame", "interactions": [${navigate("Settings")}] }""",
            )
        generated.drawingViolations.shouldBe(emptyList())
        generated.mismatches.shouldBe(emptyList())
        generated.links.shouldContainExactly("Home: `bar › back` → `Settings` ([narrow] [wide])")
        generated.files
            .getValue("HomeScreen.kt")
            .shouldContain("BarType.Child(\n                onBackClick = onBackClick,\n")
        generated
            .samples()
            .shouldContain(
                "val onBackClick: () -> Unit = rememberPenpotLink(action = actions.onBackClick) { navigate(PenpotScreenRoutes.SettingsScreen) }"
            )
    }

    @Test
    fun `the click of a layer and the one of its copy link apart 1`() {
        val api: PenpotComponentApi =
            barApi(
                listOf(
                    click("onClick", PenpotParameterContent.Callback),
                    click("onBackClick", PenpotParameterContent.LayerClick("back")),
                )
            )
        fun layers(title: String, back: String): String =
            """
            { "name": "title", "type": "frame", "interactions": [$title] },
            { "name": "back", "type": "frame", "interactions": [$back] }
            """
        with(bars(api, layers(navigate("Settings"), """{ "action": "back" }"""))) {
            drawingViolations.shouldBe(emptyList())
            mismatches.shouldBe(emptyList())
            links.shouldContainExactly(
                "Home: `bar` → `Settings` ([narrow] [wide])",
                "Home: `bar › back` → back ([narrow] [wide])",
            )
        }
        // A link of a layer that isn't clicked still goes nowhere
        bars(
                barApi(listOf(click("onBackClick", PenpotParameterContent.LayerClick("back")))),
                layers(navigate("Settings"), ""),
            )
            .mismatches
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`bar › title` has a link to `Settings`, but it isn't a click of a copy, so " +
                    "it goes nowhere: say `click` in the layer of its component, or remove the " +
                    "link"
            )
    }

    @Test
    fun `a copy of a variant without click needs no destination, and a link on it is a fault 1`() {
        val api: PenpotComponentApi =
            buttonApis
                .getValue("Inputs / button")
                .let {
                    it.copy(
                        parameters =
                            it.parameters.map { p ->
                                if (p.name == "onClick") p.copy(type = "(() -> Unit)?") else p
                            }
                    )
                }
                .copy(
                    facts = PenpotFacts(PenpotFact.Click()),
                    isClicked = true,
                    unclicked = setOf(mapOf("mode" to "static")),
                )
        fun generated(mode: String, interactions: String): PenpotGeneratedScreens {
            fun board(width: String, screen: String): String =
                """
                {
                  "screen": "$screen", "width": "$width", ${says(PenpotScreenFact.OpenedFromOutside())},
                  "root": {
                    "name": "$screen [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                    "children": [{
                      "name": "next", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                      "copy": { "component": "Inputs / button", "group": "Inputs", "properties": { "mode": "$mode" } },
                      "interactions": [$interactions],
                      "children": [{ "name": "label", "type": "text", "text": "Pay" }]
                    }]
                  }
                }
                """
            val boards: List<String> =
                listOf("narrow", "wide").flatMap {
                    listOf(board(it, "Home"), board(it, "Settings"))
                }
            return PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${boards.joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = mapOf("Inputs / button" to api),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        }
        // The same copy of the variant that is clicked goes nowhere without a link
        generated("row", "")
            .violations
            .map { it.message }
            .any { "goes nowhere" in it }
            .shouldBe(true)
        // The one that isn't needs none, and its callback is null
        with(generated("static", "")) {
            violations.filter { "goes nowhere" in it.message }.shouldBe(emptyList())
            samples().shouldNotContain("onClick = {}")
        }
        // A link on it would do nothing
        generated("static", navigate("Settings"))
            .violations
            .map { it.message }
            .any { "isn't clicked" in it && "`click`" in it }
            .shouldBe(true)
    }

    @Test
    fun `the boards of a screen link a click to the same screen 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Home", "narrow", "Next", navigate("Settings")),
                board("Home", "wide", "Next", navigate("Home")),
                board("Settings", "narrow", "Back", ""),
                board("Settings", "wide", "Back", ""),
            )
        generated.drawingViolations
            .map { it.toString() }
            .shouldContainExactly(
                "Home: `next` links to `Settings` in `[narrow]` and `Home` in `[wide]`: link both boards to the same screen"
            )
        generated.unlinked.shouldContainExactly("Settings: `next` `onClick` ([narrow] [wide])")
        // A click that goes nowhere stays a callback that does nothing, without actions
        with(generated.samples()) {
            shouldContain("        onClick = {},\n")
            shouldNotContain("SettingsScreenActions")
        }
    }

    @Test
    fun `a click linked in one board only is a mismatch 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Home", "narrow", "Next", ""),
                board("Home", "wide", "Next", navigate("Settings")),
                board("Settings", "narrow", "Back", ""),
                board("Settings", "wide", "Back", ""),
            )
        generated.drawingViolations
            .map { it.toString() }
            .shouldContainExactly(
                "Home: `next` links to `Settings` only in `[wide]`: link it in `[narrow]` too, or remove the link"
            )
    }

    @Test
    fun `the samples without links have no actions 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Home", "narrow", "Next", ""),
                board("Home", "wide", "Next", ""),
                board("Settings", "narrow", "Back", ""),
                board("Settings", "wide", "Back", ""),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            shouldNotContain("Actions(")
            shouldNotContain("rememberPenpotLink")
            shouldNotContain("kotlinx.coroutines")
        }
    }

    @Test
    fun `a screen designed for one width only is drawn at both 1`() {
        val generated: PenpotGeneratedScreens =
            generate(board("Home", "narrow", "Next", ""), board("Settings", "wide", "Back", ""))
        generated.drawingViolations.shouldBe(emptyList())
        generated.files.keys.shouldContainAll("HomeScreen.kt", "SettingsScreen.kt")
        generated.notes
            .getValue(PenpotScreenNotes.OneSize)
            .shouldContainExactly(
                "Home: there is no board `Home [wide]`",
                "Settings: there is no board `Settings [narrow]`",
            )
    }

    @Test
    fun `a dialog pairs with the sheet of the same overlay 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Share (dialog)", "wide", "Close", ""),
                board("Share (sheet)", "narrow", "Close", ""),
                board("Help (dialog)", "wide", "Close", ""),
            )
        // A dialog alone is allowed: that overlay is only used where the screens are wide
        generated.drawingViolations.shouldBe(emptyList())
        generated.files.getValue("HelpOverlay.kt")
        generated.files.getValue("ShareOverlay.kt")
    }

    @Test
    fun `an overlay is a dialog where the screens are wide and a sheet where they are narrow 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Home", "narrow", "Share", openOverlay("Share (sheet)")),
                board("Home", "wide", "Share", openOverlay("Share (dialog)")),
                board("Share (dialog)", "wide", "Close", closeOverlay),
                board("Share (sheet)", "narrow", "Close", closeOverlay),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("ShareOverlay.kt")) {
            shouldContain("public fun ShareOverlay(")
            shouldContain("it opens as a sheet where the screens are narrow and a dialog where")
            // An overlay takes the width of the window, not its height
            shouldContain("BoxWithConstraints(modifier = modifier) {")
            shouldNotContain("fillMaxSize")
        }
        with(generated.samples()) {
            shouldContain(
                "rememberPenpotLink(action = actions.onClick) { navigate(PenpotScreenRoutes.ShareOverlay) }"
            )
            shouldContain("    penpotOverlay(\n        route = PenpotScreenRoutes.ShareOverlay,")
            // A link opens it over its screen, and the one of the overlay closes it, once
            shouldContain(
                "navigate = { navController.penpotNavigate(from = PenpotScreenRoutes.HomeScreen, to = it) },"
            )
            shouldContain(
                "back = { navController.penpotBack(from = PenpotScreenRoutes.ShareOverlay) },"
            )
            shouldContain("narrow = PenpotOverlayPlacement.Sheet,")
            shouldContain("wide = PenpotOverlayPlacement.Dialog,")
            shouldContain("remember(navController) { navController.penpotScreenOverlays() }")
            shouldContain("popExitTransition = { PenpotScreenMotion.popExit },")
            shouldContain("    }\n    PenpotScreenOverlays(overlays)\n}")
            shouldContain("    setOf(PenpotScreenRoutes.ShareOverlay)\n")
            // The reference of the dialog is drawn in a wide window, so the overlay draws its
            // dialog
            shouldContain("""reference = "wide/ShareOverlay.png", dialog = true)""")
            shouldContain("""reference = "narrow/ShareOverlay.png")""")
            shouldContain(".then(if (board.dialog) DialogWindow else Modifier)")
            shouldContain(".requiredWidth(SampleTheme.breakpoint.wide)")
        }
        generated.links.shouldContainExactly(
            "Home: `next` → `Share (overlay)` ([narrow] [wide])",
            "Share (overlay): `next` → back ([narrow] [wide])",
        )
    }

    @Test
    fun `a drawer is only narrow and an overlay of a kind has its width 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Menu (drawer)", "narrow", "Close", closeOverlay),
                board("Share (dialog)", "narrow", "Close", ""),
                board("Share (sheet)", "narrow", "Close", ""),
            )
        generated.drawingViolations
            .map { it.toString() }
            .shouldContainExactly(
                "Share (dialog): a dialog is a `[wide]` board: rename `Share (dialog) [narrow]`",
                "Share (dialog): there are several boards `Share (dialog) [narrow]` and `Share (sheet) [narrow]`: rename one",
            )
        generated.files
            .getValue("MenuOverlay.kt")
            .shouldContain("it opens as a drawer where the screens are narrow")
    }

    @Test
    fun `a sheet without a dialog is only narrow 1`() {
        val generated: PenpotGeneratedScreens =
            generate(board("Filters (sheet)", "narrow", "Close", closeOverlay))
        generated.drawingViolations.shouldBe(emptyList())
        generated.files
            .getValue("FiltersOverlay.kt")
            .shouldContain("it opens as a sheet where the screens are narrow")
    }

    @Test
    fun `a dialog without a sheet is only wide 1`() {
        val generated: PenpotGeneratedScreens =
            generate(board("Filters (dialog)", "wide", "Close", closeOverlay))
        generated.drawingViolations.shouldBe(emptyList())
        generated.files
            .getValue("FiltersOverlay.kt")
            .shouldContain("it opens as a dialog where the screens are wide")
    }

    @Test
    fun `a sheet with a drawer is still only narrow 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Filters (sheet)", "narrow", "Close", closeOverlay),
                board("Menu (drawer)", "narrow", "Close", closeOverlay),
            )
        generated.drawingViolations.shouldBe(emptyList())
    }

    @Test
    fun `a panel is at the end of a wide window and as big as a narrow one 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                board("Home", "narrow", "Help", openOverlay("Help (panel)")),
                board("Home", "wide", "Help", openOverlay("Help (panel)")),
                panel("Help", "narrow", ""),
                panel("Help", "wide", panelWidth),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HelpOverlay.kt")) {
            shouldContain(
                "The Penpot overlay `Help (panel) [narrow]` and `Help (panel) [wide]`: it opens " +
                    "as a page as big as the window where the screens are narrow and a panel " +
                    "where the screens are wide."
            )
            val (narrow: String, wide: String) =
                substringAfter("private fun HelpOverlayNarrow(")
                    .split("private fun HelpOverlayWide(")
            narrow.shouldContain(
                """
                |        modifier = modifier
                |            .fillMaxSize()
                |            .verticalScroll(rememberScrollState()),
                """
                    .trimMargin()
            )
            wide.shouldContain(
                """
                |        modifier = modifier
                |            .width(SampleTheme.size.column)
                |            .fillMaxHeight()
                |            .verticalScroll(rememberScrollState()),
                """
                    .trimMargin()
            )
            wide.shouldNotContain("fillMaxSize")
        }
        with(generated.samples()) {
            shouldContain("narrow = PenpotOverlayPlacement.Panel,")
            shouldContain("wide = PenpotOverlayPlacement.Panel,")
            shouldContain("""reference = "wide/HelpOverlay.png", dialog = true)""")
            shouldContain("""reference = "narrow/HelpOverlay.png")""")
        }
        generated.links.shouldContainExactly(
            "Home: `next` → `Help (overlay)` ([narrow] [wide])",
            "Help (overlay): `next` → back ([narrow] [wide])",
        )
    }

    @Test
    fun `a panel whose board hugs its layers is as high as the window and scrolls them 1`() {
        val hugs = """"layoutItemVSizing": "auto","""
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                panel("Help", "narrow", hugs),
                panel("Help", "wide", "$hugs $panelWidth"),
            )
        generated.drawingViolations.shouldBe(emptyList())
        generated.files
            .getValue("HelpOverlay.kt")
            .substringAfter("private fun HelpOverlayWide(")
            .shouldContain(
                """
                |        modifier = modifier
                |            .width(SampleTheme.size.column)
                |            .fillMaxHeight(),
                |    ) {
                |        Column(
                |            modifier = Modifier
                |                .weight(1f)
                |                .verticalScroll(rememberScrollState()),
                """
                    .trimMargin()
            )
    }

    @Test
    fun `a panel may be a sheet in a narrow window 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                panel("Help", "wide", panelWidth),
                board("Help (sheet)", "narrow", "Close", closeOverlay),
            )
        generated.drawingViolations.shouldBe(emptyList())
        generated.samples().shouldContain("narrow = PenpotOverlayPlacement.Sheet,")
    }

    @Test
    fun `a panel without a width is a violation 1`() {
        generateWith(layoutTokens, panel("Help", "wide", ""))
            .drawingViolations
            .map { it.toString() }
            .shouldContainExactly(
                "Help (panel) [wide]: a panel at the side has no sizing token in its width, so it would be as wide as the window: apply one",
            )
    }

    @Test
    fun `the samples without panels have no place for them 1`() {
        generate(board("Filters (dialog)", "wide", "Close", closeOverlay))
            .samples()
            .shouldNotContain("anel")
    }

    @Test
    fun `what several screens have in the same place stays still and the rest fades 1`() {
        fun screen(name: String, label: String): String =
            """
            {
              "screen": "$name", "width": "wide",
              "root": {
                "name": "$name [wide]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                "children": [{
                  "name": "top", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                  "children": [${button("menu", "Menu")}, ${button("own", label)}]
                }, {
                  "name": "body", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                  "children": [${button("first", "$label 1")}, ${button("second", "$label 2")}]
                }]
              }
            }
            """
        val generated: PenpotGeneratedScreens =
            generate(screen("Orders", "Sort"), screen("Clients", "Filter"))
        generated.drawingViolations.shouldBe(emptyList())
        val code: String = generated.files.getValue("OrdersScreen.kt")
        // The menu, the other button beside it, and all that is under them as one part
        Regex("""penpotScreenPart\(.*\)""")
            .findAll(code)
            .map { it.value.replace(Regex("#\\w+"), "#texts") }
            .toList()
            .shouldContainExactly(
                """penpotScreenPart("Inputs / button #texts")""",
                "penpotScreenPart()",
                "penpotScreenPart()",
            )
        generated.files
            .getValue("PenpotScreenMotion.kt")
            .shouldContain("internal fun Modifier.penpotScreenPart(still: String? = null)")
        // Nothing changes in the parts of a design with only one screen
        generate(screen("Orders", "Sort"))
            .files
            .getValue("OrdersScreen.kt")
            .shouldNotContain("penpotScreenPart")
    }

    @Test
    fun `a screen is a detail of the one whose clicked layer it does not have 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Orders", "wide", "Clients", navigate("Clients")),
                board("Clients", "wide", "Clients", navigate("Client")),
                board("Client", "wide", "Edit", """{ "action": "back" }"""),
            )
        generated.drawingViolations.shouldBe(emptyList())
        generated.files
            .getValue("OrdersScreenSample.kt")
            .shouldContain(
                "navController.penpotNavigate(from = PenpotScreenRoutes.OrdersScreen, to = it)"
            )
        generated.files.getValue("ClientsScreenSample.kt").run {
            shouldContain("                        PenpotScreenRoutes.ClientScreen,\n")
            shouldContain("to = it, isDetail = it in details)")
        }
    }

    @Test
    fun `a menu is as big as its layers and opens next to what opens it 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                board("Orders", "wide", "Sort", navigate("Orders - Sort (menu)")),
                menu("Orders - Sort (menu)", hugs),
            )
        generated.drawingViolations.shouldBe(emptyList())
        generated.notes.values.flatten().filter { "Sort" in it }.shouldBe(emptyList())
        with(generated.files.getValue("OrdersSortOverlay.kt")) {
            shouldContain("it opens as a menu next to what opens it where the screens are wide")
            shouldNotContain("fillMax")
            shouldNotContain("verticalScroll")
        }
        with(generated.samples()) {
            shouldContain("narrow = PenpotOverlayPlacement.Menu,")
            shouldContain("wide = PenpotOverlayPlacement.Menu,")
        }
        generated.files
            .getValue("PenpotScreenMotion.kt")
            .shouldContain("if (before == null) SampleClickAnchor.bounds else before.anchor")
    }

    @Test
    fun `a menu with a fixed height is a violation 1`() {
        generate(menu("Orders - Sort (menu)", """"width": 240, "layoutItemHSizing": "auto","""))
            .drawingViolations
            .map { it.message }
            .shouldContainExactly(
                "the menu has a fixed height: make it hug its content, as it is as high as its options"
            )
    }

    @Test
    fun `a board narrower than any window is a menu without its suffix 1`() {
        fun named(vararg boards: String): JsonObject =
            PenpotMenus.named(parsed("""{ "screens": [${boards.joinToString()}] }"""))
        val orders: String = board("Orders", "wide", "Sort", navigate("Orders - Sort"))
        val sort: String = menu("Orders - Sort", hugs)
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens = (named(orders, sort)),
                    tokensJson = tokens,
                    apis = buttonApis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        generated.links.first().shouldBe("Orders: `next` → `Orders - Sort (overlay)` ([wide])")
        generated.notes
            .getValue(PenpotScreenNotes.UnnamedMenus)
            .shouldContainExactly("Orders - Sort [wide]")
        // A board as wide as a phone, or as high as one, is a screen
        named(orders, sort.replace("240", "390")).toString().shouldNotContain("(menu)")
        named(orders, menu("Orders - Sort", """"width": 240,"""))
            .toString()
            .shouldNotContain("(menu)")
    }

    @Test
    fun `a copy of a sealed variant property takes the class of its value 1`() {
        val days: String =
            listOf(
                    day("today", "\"purpose\": \"events\"", "day" to "18", "dot" to "•"),
                    day(
                        "closed",
                        "\"purpose\": \"status\", \"state\": \"variance\"",
                        "day" to "19",
                    ),
                    day("holiday", "\"purpose\": \"holiday\"", "day" to "25"),
                )
                .joinToString()
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(days).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = dayApis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain(
                "            purpose = DayPurpose.Events(\n" +
                    "                dot = dot,\n" +
                    "            ),\n"
            )
            shouldContain(
                "            purpose = DayPurpose.Status(\n" +
                    "                state = DayState.Variance,\n" +
                    "            ),\n"
            )
            shouldContain("            purpose = DayPurpose.Holiday,\n")
        }
        with(generated.samples()) {
            shouldContain("dot = \"•\",")
            shouldContain("closedDay = \"19\",")
        }
    }

    @Test
    fun `a board that spreads its layers keeps its gap as the minimum one 1`() {
        fun generated(gap: String): PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    """
                    {
                      "name": "actions", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                      "layoutJustifyContent": "space-between",
                      "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", $gap
                      "children": [
                        ${text("hint", """"layoutItemHSizing": "fill",""")},
                        ${text("total")}
                      ]
                    }
                    """
                ),
            )
        val spread: PenpotGeneratedScreens =
            generated(
                """
                "layoutGap": { "columnGap": 12, "rowGap": 12 },
                "appliedTokens": { "columnGap": "space.sm", "rowGap": "space.sm" },
                """
            )
        spread.drawingViolations.shouldBe(emptyList())
        spread.files
            .getValue("HomeScreen.kt")
            .shouldContain(
                "horizontalArrangement = PenpotScreenMinimumGap(Arrangement.SpaceBetween, SampleTheme.space.sm),"
            )
        spread.files
            .getValue("PenpotScreenMinimumGap.kt")
            .shouldContain("internal data class PenpotScreenMinimumGap(")

        val without: PenpotGeneratedScreens = generated("")
        without.drawingViolations.shouldBe(emptyList())
        without.files
            .getValue("HomeScreen.kt")
            .shouldContain("horizontalArrangement = Arrangement.SpaceBetween,")
        ("PenpotScreenMinimumGap.kt" in without.files).shouldBe(false)
    }

    @Test
    fun `a copy that hugs the layers that fill its main has its own width 1`() {
        fun figures(layer: String, root: String = "fix", rootTokens: String = ""): String =
            """
            { "components": { "Cards / figures": [{ "root": {
              "name": "Cards / figures", "type": "frame", "width": 360, "height": 20,
              "layout": "flex", "layoutFlexDir": "column", $rootTokens
              "layoutItemHSizing": "$root", "layoutItemVSizing": "auto",
              "children": [{
                "name": "title", "type": "text", "width": 360, "height": 20,
                "growType": "${if (layer == "fill") "auto-height" else "auto-width"}",
                "layoutItemHSizing": "$layer",
                "appliedTokens": { "typography": "type.body", "fill": "color.surface" }
              }]
            } }] } }
            """
        fun code(components: String, copy: String): String {
            val apis: Map<String, PenpotComponentApi> =
                PenpotComponentGenerator(
                        sources = PenpotComponents.parse(components),
                        tokens = PenpotTokens.parse(layoutTokens),
                        config =
                            PenpotComponentsConfig(
                                packageName = "com.example.design",
                                themeName = "Sample",
                            ),
                    )
                    .generate()
                    .also { it.drawingViolations.shouldBe(emptyList()) }
                    .apis
            val row =
                """
                {
                  "name": "summary", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "layoutWrapType": "wrap", "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                  "children": [{
                    "name": "figures", "type": "frame",
                    "layoutItemHSizing": "$copy", "layoutItemVSizing": "auto",
                    "copy": { "component": "Cards / figures", "group": "Cards" },
                    "children": [{ "name": "title", "type": "text", "text": "March" }]
                  }]
                }
                """
            val generated: PenpotGeneratedScreens =
                PenpotScreensGenerator(
                        screens =
                            parsed(
                                """{ "screens": [${home(row).joinToString()}], "components": {}, "images": {} }"""
                            ),
                        tokensJson = layoutTokens,
                        apis = apis,
                        packageName = "com.example.design",
                        themeName = "Sample",
                    )
                    .generate()
            generated.drawingViolations.shouldBe(emptyList())
            return generated.files.getValue("HomeScreen.kt")
        }
        code(figures("fill"), copy = "auto").run {
            shouldContain(".width(IntrinsicSize.Max)")
            shouldContain("import androidx.compose.foundation.layout.IntrinsicSize\n")
        }
        code(figures("fill"), copy = "fill").shouldNotContain(".width(IntrinsicSize")
        code(figures("auto"), copy = "auto").shouldNotContain(".width(IntrinsicSize")
        // The component has its own width
        code(figures("fill", root = "auto"), copy = "auto").shouldNotContain(".width(IntrinsicSize")
        val token = """"appliedTokens": { "width": "size.column" },"""
        code(figures("fill", rootTokens = token), copy = "auto")
            .shouldNotContain(".width(IntrinsicSize")
    }

    @Test
    fun `a board that wraps its layers is a flow row 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    """
                    {
                      "name": "fields", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                      "layoutWrapType": "wrap", "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                      "layoutGap": { "columnGap": 16, "rowGap": 12 },
                      "appliedTokens": { "columnGap": "space.md", "rowGap": "space.sm" },
                      "children": [{
                        "name": "name", "type": "text", "text": "name", "growType": "auto-width",
                        "layoutItemHSizing": "fill", "layoutItemMinW": 256,
                        "appliedTokens": {
                          "typography": "type.body", "fill": "color.surface", "layoutItemMinW": "size.column"
                        }
                      }]
                    }
                    """
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("import androidx.compose.foundation.layout.FlowRow\n")
            shouldContain("FlowRow(\n")
            shouldContain("horizontalArrangement = Arrangement.spacedBy(SampleTheme.space.md),")
            shouldContain("verticalArrangement = Arrangement.spacedBy(SampleTheme.space.sm),")
            // It breaks its lines by the minimum width, as Penpot, and grows to fill its line
            shouldContain(".width(SampleTheme.size.column)\n")
            shouldContain(".weight(1f)")
            shouldNotContain("widthIn")
            // Its lines hug their layers, so all of them are drawn, as Penpot, past a fixed board
            shouldContain(".wrapContentHeight(align = Alignment.Top, unbounded = true)")
            shouldContain("import androidx.compose.foundation.layout.wrapContentHeight\n")
        }
    }

    @Test
    fun `a board that wraps its layers and fills its height keeps the height of its parent 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    """
                    {
                      "name": "fields", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                      "layoutWrapType": "wrap", "layoutItemHSizing": "fill", "layoutItemVSizing": "fill",
                      "children": [${text("name")}]
                    }
                    """
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("FlowRow(\n")
            shouldNotContain("wrapContentHeight")
        }
    }

    @Test
    fun `a centered text keeps its alignment 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(text("title", """"textAlign": "center",""") + "," + text("body")),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain(
                "style = SampleTheme.type.body.copy(color = SampleTheme.color.surface, textAlign = TextAlign.Center),"
            )
            shouldContain("style = SampleTheme.type.body.copy(color = SampleTheme.color.surface),")
            shouldContain("import androidx.compose.ui.text.style.TextAlign\n")
        }
    }

    @Test
    fun `the opacity of a layer and the one that only a copy has are drawn with their token 1`() {
        val tokens: String =
            layoutTokens.replace(
                """"radius": { "xl"""",
                """"opacity": { "disabled": { "${'$'}type": "opacity", "${'$'}value": "0.38" } }, "radius": { "xl"""",
            )
        fun generated(more: String): PenpotGeneratedScreens =
            generateWith(
                tokens,
                *home(button("next", "Next").replaceFirst("{", "{ $more") + "," + text("body")),
            )
        val token = "\"appliedTokens\": { \"opacity\": \"opacity.disabled\" },"
        generated(""""opacity": 0.38, $token""").run {
            drawingViolations.shouldBe(emptyList())
            files.getValue("HomeScreen.kt").run {
                shouldContain(".alpha(SampleTheme.opacity.disabled)")
                shouldContain("import androidx.compose.ui.draw.alpha\n")
            }
        }
        generated("").files.getValue("HomeScreen.kt").shouldNotContain("alpha(")
        fun message(more: String): String =
            generated(more).drawingViolations.map { it.message }.distinct().single()
        message(""""opacity": 0.38,""")
            .shouldContain(
                "`next`: its opacity is 0.38 without a token: apply an opacity token to it: " +
                    "`opacity.disabled` is 0.38"
            )
        message(""""blur": { "type": "layer-blur", "value": 4 },""")
            .shouldContain("`next` has a blur, which only a component draws")
        message(""""opacity": 1, "mainEffects": "the opacity",""")
            .shouldContain("`next` changes the opacity of `Inputs / button`, which draws it")
    }

    @Test
    fun `an image of a screen with one color is painted by the theme 1`() {
        val code: String =
            """
            {
              "name": "code", "type": "frame", "width": 256, "height": 256,
              "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
              "appliedTokens": { "width": "size.column", "height": "size.column" },
              "copy": { "component": "Images / qr code", "group": "Images" }
            }
            """
        fun generated(masks: Map<String, PenpotMask>): PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(code).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis = emptyMap(),
                    packageName = "com.example.design",
                    themeName = "Sample",
                    masks = masks,
                )
                .generate()
        val mask = PenpotMask("color.surface", background = "color.surface", border = null)
        generated(mapOf("Images / qr code" to mask)).run {
            drawingViolations.shouldBe(emptyList())
            files.getValue("HomeScreen.kt").run {
                shouldContain("colorFilter = ColorFilter.tint(SampleTheme.color.surface),")
                shouldContain(".background(color = SampleTheme.color.surface)")
            }
        }
        generated(emptyMap()).files.getValue("HomeScreen.kt").shouldNotContain("colorFilter")
    }

    @Test
    fun `an image of a screen that is custom is a parameter 1`() {
        val ticket: String =
            """
            {
              "name": "ticket", "type": "frame", "width": 256, "height": 256,
              "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
              "appliedTokens": { "width": "size.column", "height": "size.column" },
              "copy": { "component": "Images / qr code", "group": "Images" },
              ${says(PenpotFact.Custom("qr-code"))}
            }
            """
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${home(ticket).joinToString()}], "components": {}, "images": {} }"""
                    ),
                tokensJson = layoutTokens,
                apis = emptyMap(),
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()
            .run {
                drawingViolations.shouldBe(emptyList())
                files.getValue("HomeScreen.kt").run {
                    shouldContain("    ticket: @Composable () -> Unit,\n")
                    shouldContain(".width(SampleTheme.size.column)")
                    shouldContain("propagateMinConstraints = true) { ticket() }")
                    shouldNotContain("SampleTheme.image")
                }
                // The sample still shows the picture of the design
                files
                    .getValue("HomeScreenSample.kt")
                    .shouldContain(
                        "ticket = { Image(painter = SampleTheme.image.qrCode, contentDescription = null) },"
                    )
            }
    }

    @Test
    fun `a custom image in a slot of a copy has its picture as sample 1`() {
        val card: String =
            """
            {
              "name": "card", "type": "frame",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Tickets / ticket-card", "group": "Tickets" },
              "children": [{
                "name": "ticket", "type": "frame",
                "copy": { "component": "Images / qr code", "group": "Images" },
                ${says(PenpotFact.Custom("qr-code"))}
              }]
            }
            """
        val api =
            PenpotComponentApi(
                penpotName = "Tickets / ticket-card",
                function = "TicketCard",
                typeParameters = emptyList(),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "ticket",
                            type = "@Composable () -> Unit",
                            kind = PenpotComponentParameter.Kind.Slot,
                            content = PenpotParameterContent.Slot("ticket", takes = emptyList()),
                            doc = "the content of `ticket`, a copy of `Images / qr code`.",
                            hasDefault = false,
                        )
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
            )
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${home(card).joinToString()}], "components": {}, "images": {} }"""
                    ),
                tokensJson = tokens,
                apis = mapOf("Tickets / ticket-card" to api),
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()
            .run {
                drawingViolations.shouldBe(emptyList())
                files
                    .getValue("HomeScreen.kt")
                    .shouldContain("    ticket: @Composable () -> Unit,\n")
                files
                    .getValue("HomeScreenSample.kt")
                    .shouldContain(
                        "ticket = { Image(painter = SampleTheme.image.qrCode, contentDescription = null) },"
                    )
            }
    }

    @Test
    fun `the glow of an image of a screen is drawn with that image 1`() {
        fun generated(glow: String): PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """
                        {
                          "screens": [${
                            home(
                                """
                                {
                                  "name": "cover", "type": "frame", "width": 256, "height": 256,
                                  "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
                                  "appliedTokens": { "width": "size.column", "height": "size.column" },
                                  "copy": { "component": "Images / place", "group": "Images" },
                                  ${says(PenpotFact.Glow(PenpotGlow.Reflection))}, "shadows": 1, "glow": [$glow]
                                }
                                """
                            ).joinToString()
                          }],
                          "components": {}, "images": {}
                        }
                        """
                        ),
                    tokensJson = layoutTokens,
                    apis = emptyMap(),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        val shadow = """{ "offsetX": 0, "offsetY": 16, "blur": 28, "spread": 0, "opacity": 0.6 }"""
        generated(shadow).run {
            drawingViolations.shouldBe(emptyList())
            val code: String = files.getValue("HomeScreen.kt")
            code.shouldContain(".imageGlow(")
            code.shouldContain("image = SampleTheme.image.place")
            code.shouldContain("reflects = true")
            files.getValue("PenpotScreenGlow.kt").run {
                shouldContain("internal fun Modifier.imageGlow(")
                shouldContain("private fun rememberImageColor(")
            }
        }
        generated("")
            .drawingViolations
            .map { it.message }
            .distinct()
            .single()
            .shouldContain("`cover` is `effects.glow: reflection`, and it has no drop shadow")
    }

    @Test
    fun `a minimum or a maximum size without a token is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(text("name", """"layoutItemHSizing": "fill", "layoutItemMaxW": 1080,""")),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`name`: its maximum width 1080 has no token: apply a sizing token to it: none is 1080, and the closest is `breakpoint.wide` (840)"
            )
    }

    @Test
    fun `a copy that keeps the fixed width that its main leaves to the layout is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            fixedCopy(buttonMain(""""layoutFlexDir": "row", "layoutItemVSizing": "auto","""))
        generated.drawingViolations
            .map { it.screen }
            .shouldContainExactly("Home [narrow]", "Home [wide]")
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`actions › next`: width 320 is fixed without a sizing token, and `Inputs / button` leaves its width to the layout it is in, so the screen would drop it: apply a sizing token to its width, or make it fill or hug"
            )
    }

    @Test
    fun `a copy that keeps the fixed height of a main that spreads its layers is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            fixedCopy(
                buttonMain(
                    """
                    "layoutFlexDir": "column", "layoutJustifyContent": "space-between",
                    "layoutItemHSizing": "auto",
                    """
                )
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`actions › next`: height 48 is fixed without a sizing token, and `Inputs / button` leaves its height to the layout it is in, so the screen would drop it: apply a sizing token to its height, or make it fill or hug"
            )
    }

    @Test
    fun `a copy that keeps a size that its main owns is not a violation 1`() {
        // A sizing token
        fixedCopy(
                buttonMain(
                    """
                    "layoutFlexDir": "row", "layoutItemVSizing": "auto",
                    "appliedTokens": { "width": "size.column" },
                    """
                )
            )
            .drawingViolations
            .shouldBe(emptyList())
        // A maximum width with its token
        fixedCopy(
                buttonMain(
                    """
                    "layoutFlexDir": "row", "layoutItemVSizing": "auto", "layoutItemMaxW": 320,
                    "appliedTokens": { "layoutItemMaxW": "size.column" },
                    """
                )
            )
            .drawingViolations
            .shouldBe(emptyList())
        // A fixed height of a column that neither spreads nor fills its layers is the main's own
        fixedCopy(buttonMain(""""layoutFlexDir": "column", "layoutItemHSizing": "auto","""))
            .drawingViolations
            .shouldBe(emptyList())
        // An official component of Material 3 has the size of Material
        fixedCopy(
                buttonMain(""""layoutFlexDir": "row", "layoutItemVSizing": "auto",""")
                    .replace(
                        """"group": "Inputs" }""",
                        """"group": "Inputs", ${says(PenpotFact.Official(PenpotMaterial3Component.NavigationBar))} }""",
                    )
            )
            .drawingViolations
            .shouldBe(emptyList())
    }

    @Test
    fun `a copy written by hand that keeps a fixed size of its main is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            fixedCopy(
                buttonMain(""""layoutFlexDir": "column", "layoutItemHSizing": "auto","""),
                handWritten = setOf("Inputs / button"),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`actions › next`: height 48 is fixed without a sizing token, and `Inputs / button` leaves its height to the layout it is in, so the screen would drop it: apply a sizing token to its height, or make it fill or hug"
            )
    }

    @Test
    fun `a screen as high as the window scrolls if its layers don't fit 1`() {
        fun code(sizing: String): String {
            val generated: PenpotGeneratedScreens =
                generateWith(
                    layoutTokens,
                    *home(text("title"), root = """"layoutItemVSizing": "$sizing","""),
                )
            generated.drawingViolations.shouldBe(emptyList())
            return generated.files.getValue("HomeScreen.kt")
        }
        val wholeScroll =
            Regex("""\.fillMaxSize\(\)\s+\.verticalScroll\(rememberScrollState\(\)\)""")
        wholeScroll.findAll(code("fix")).count().shouldBe(2)
        // One that hugs its layers always scrolls them, out of its bars
        wholeScroll.findAll(code("auto")).count().shouldBe(0)
        code("auto").shouldContain(".verticalScroll(rememberScrollState())")
    }

    @Test
    fun `the texts of the screens are never cut in silence 1`() {
        fun row(vararg layers: String): String =
            """
            {
              "name": "total", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
              "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
              "children": [${layers.joinToString()}]
            }
            """
        fun code(children: String): String {
            val generated: PenpotGeneratedScreens = generateWith(layoutTokens, *home(children))
            generated.drawingViolations.shouldBe(emptyList())
            return generated.files.getValue("HomeScreen.kt").substringAfter("HomeScreenNarrow(")
        }
        // The label gives way, and the amount stays whole
        val price: String = text("1.290 €")
        code(row(text("label"), price)).run {
            shouldContain("weight(1f, fill = false)")
            shouldContain("maxLines = 1,")
        }
        code(row(price, text("label"))).shouldNotContain("weight(")
        // None of the chips of a week is the label of the others
        val days: List<String> = listOf("Mon", "Tue", "Wed").map { button(it, label = it) }
        generate(*home(row(*days.toTypedArray())))
            .files
            .getValue("HomeScreen.kt")
            .shouldNotContain("weight(1f, fill = false)")
        code(text("label", """${says(PenpotFact.Lines(3))},""")).shouldContain("maxLines = 3,")
        code(text("label", """"layoutItemHSizing": "fill",""").replace("auto-width", "auto-height"))
            .shouldNotContain("maxLines")
    }

    @Test
    fun `a board that scrolls keeps its gap between the layers that scroll 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    text("title", """"fixedScroll": true,""") + "," + text("body"),
                    root =
                        """
                        "layoutItemVSizing": "auto", "layoutGap": { "rowGap": 16 },
                        "appliedTokens": { "rowGap": "space.md" },
                        """,
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            // Between the fixed layers and the scroll, and between the layers that scroll
            Regex("""verticalArrangement = Arrangement.spacedBy\(SampleTheme.space.md\)""")
                .findAll(this)
                .count()
                .shouldBe(4)
            shouldContain(".verticalScroll(rememberScrollState()),")
        }
    }

    @Test
    fun `a row that says that it scrolls scrolls its layers with its padding 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    chips(
                        """
                        ${says(PenpotFact.Scrolls)}, "layoutItemHSizing": "fill", "width": 600,
                        "layoutPadding": { "p1": 0, "p2": 16, "p3": 0, "p4": 16 },
                        """,
                        tokens = """, "p2": "space.md", "p4": "space.md"""",
                    )
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain(
                "        Row(\n" +
                    "            modifier = Modifier\n" +
                    "                .fillMaxWidth()\n" +
                    "                .horizontalScroll(rememberScrollState())\n" +
                    "                .padding(end = SampleTheme.space.md, start = SampleTheme.space.md),\n"
            )
            shouldContain("import androidx.compose.foundation.horizontalScroll\n")
            shouldContain("import androidx.compose.foundation.rememberScrollState\n")
        }
    }

    @Test
    fun `a row whose layers Penpot cuts scrolls them, and one that shows them or fits doesn't 1`() {
        fun generated(extra: String, tokens: String = ""): String =
            generateWith(layoutTokens, *home(chips(extra, tokens)))
                .also { it.drawingViolations.shouldBe(emptyList()) }
                .files
                .getValue("HomeScreen.kt")
        // 3 × 120 + 2 × 12 = 384, wider than 300
        generated(""""layoutItemHSizing": "fill", "width": 300,""")
            .shouldContain(".horizontalScroll(rememberScrollState())")
        generated(""""layoutItemHSizing": "fix", "width": 256,""", """, "width": "size.column"""")
            .shouldContain(".horizontalScroll(rememberScrollState())")
        generated(""""layoutItemHSizing": "fill", "width": 300, "showContent": true,""")
            .shouldNotContain("horizontalScroll")
        generated(""""layoutItemHSizing": "fill", "width": 384,""")
            .shouldNotContain("horizontalScroll")
    }

    @Test
    fun `a row that says that it scrolls and can't is a violation 1`() {
        fun violations(vararg children: String): List<String> =
            generateWith(layoutTokens, *home(children.joinToString()))
                .drawingViolations
                .map { it.toString() }
                .filter { it.startsWith("Home [narrow]") }
        val scrolls = """${says(PenpotFact.Scrolls)},"""
        violations(chips("""$scrolls "layoutItemHSizing": "auto", "width": 384,"""))
            .shouldContainExactly(
                "Home [narrow]: `chips` is `scroll: horizontal`, but its width hugs its " +
                    "layers, so they always fit: make it fill its parent or give it a sizing " +
                    "token"
            )
        violations(
                chips(
                    """$scrolls "layoutItemHSizing": "fill", "layoutFlexDir": "column", "width": 384,"""
                )
            )
            .shouldContainExactly(
                "Home [narrow]: `chips` is `scroll: horizontal`, but it is a column: make " +
                    "it a row, or remove it"
            )
        violations(
                chips(
                    """$scrolls "layoutItemHSizing": "fill", "width": 300,""",
                    children = text("all", """"layoutItemHSizing": "fill", "width": 120,"""),
                )
            )
            .shouldContainExactly(
                "Home [narrow]: `all` fills the width of `chips`, which scrolls horizontally: " +
                    "make it hug its layers or give it a sizing token"
            )
        violations(
                chips(
                    """$scrolls "layoutItemHSizing": "fill", "width": 300,""",
                    children =
                        chips(
                                """$scrolls "layoutItemHSizing": "fix", "width": 256,""",
                                tokens = """, "width": "size.column"""",
                            )
                            .replace("\"chips\"", "\"tags\""),
                )
            )
            .shouldContainExactly(
                "Home [narrow]: `tags` is `scroll: horizontal` inside `chips`, which " +
                    "scrolls horizontally too and gives it no width: scroll only one of them"
            )
    }

    @Test
    fun `a copy that says that it scrolls scrolls in its place 1`() {
        val copy: String =
            button("save", "Save")
                .replace("\"layoutItemHSizing\": \"auto\"", "\"layoutItemHSizing\": \"fill\"")
                .replace(
                    "\"name\": \"save\",",
                    "\"name\": \"save\", ${says(PenpotFact.Scrolls)},",
                )
        val generated: PenpotGeneratedScreens = generateWith(layoutTokens, *home(copy))
        generated.drawingViolations.shouldBe(emptyList())
        generated.files
            .getValue("HomeScreen.kt")
            .shouldContain(
                "            modifier = Modifier\n" +
                    "                .fillMaxWidth()\n" +
                    "                .horizontalScroll(rememberScrollState()),\n"
            )
        val hugging: String =
            button("save", "Save")
                .replace(
                    "\"name\": \"save\",",
                    "\"name\": \"save\", ${says(PenpotFact.Scrolls)},",
                )
        generateWith(layoutTokens, *home(hugging))
            .drawingViolations
            .map { it.toString() }
            .shouldContain(
                "Home [narrow]: `save` has `scroll: horizontal`, but its width hugs its " +
                    "component, so it always fits: make it fill its parent or give it a sizing " +
                    "token"
            )
    }

    @Test
    fun `the corners and the shadow of a board come from their tokens 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    """
                    {
                      "name": "card", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                      "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "fills": 1, "shadows": 1,
                      "r1": 24, "r2": 24,
                      "appliedTokens": { "fill": "color.surface", "shadow": "shadow.md", "r1": "radius.xl", "r2": "radius.xl" },
                      "children": [${text("title")}]
                    },
                    {
                      "name": "glass", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                      "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "shadows": 1, "r3": 8,
                      "appliedTokens": { "shadow": "shadow.glass" },
                      "children": [${text("label")}]
                    }
                    """
                ),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`glass`: its bottomEnd radius is 8 without a token: apply a radius token to it: none is 8, and the closest is `radius.xl` (24)",
            )
    }

    @Test
    fun `the shape of a board is the one of its radius tokens 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    """
                    {
                      "name": "card", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                      "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "fills": 1, "shadows": 1,
                      "r1": 24, "r2": 24,
                      "appliedTokens": { "fill": "color.surface", "shadow": "shadow.md", "r1": "radius.xl", "r2": "radius.xl" },
                      "children": [${text("title")}]
                    }
                    """
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            val shape =
                "RoundedCornerShape(topStart = SampleTheme.radius.xl, topEnd = SampleTheme.radius.xl)"
            shouldContain(".dropShadow(shape = $shape, shadow = SampleTheme.shadow.md)")
            shouldContain(".background(color = SampleTheme.color.surface, shape = $shape)")
        }
    }

    @Test
    fun `the bars pinned to the edges of a screen are its insets 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    inset("top inset") +
                        "," +
                        text("body") +
                        "," +
                        inset("bottom inset") +
                        "," +
                        bar(
                            "header",
                            "top",
                            """{ "top": 0, "left": 0, "right": 0, "bottom": 700 }""",
                        ) +
                        "," +
                        bar(
                            "tabs",
                            "bottom",
                            """{ "top": 700, "left": 0, "right": 0, "bottom": 0 }""",
                        ),
                    root = """"layoutItemVSizing": "auto",""",
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("    PenpotScreenBars(\n")
            shouldContain("Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {")
            shouldContain("Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {")
            shouldContain("    ) { bars ->\n")
            // The insets of the board are the padding of the bars, which isn't added twice
            shouldContain("Spacer(modifier = Modifier.height(bars.calculateTopPadding()))")
            shouldContain("Spacer(modifier = Modifier.height(bars.calculateBottomPadding()))")
            shouldNotContain("padding(paddingValues = bars)")
        }
        generated.files
            .getValue("PenpotScreenBars.kt")
            .shouldContain("internal fun PenpotScreenBars(")
    }

    @Test
    fun `a bar pinned over content without an inset is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    text("body") +
                        "," +
                        bar(
                            "header",
                            "top",
                            """{ "top": 0, "left": 0, "right": 0, "bottom": 700 }""",
                        ),
                    root = """"layoutItemVSizing": "auto",""",
                ),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`header` is pinned over the top of the content, which doesn't start with a " +
                    "copy of a component with `systemBar: pinned`: put one there, as high as " +
                    "the bar, so the board shows the content as the app"
            )
    }

    @Test
    fun `a layer pinned away from an edge is a violation 1`() {
        // Its inset is in its place, and nothing else is told without it either
        for (first: String in listOf("", inset("top inset") + ",")) {
            val generated: PenpotGeneratedScreens =
                generateWith(
                    layoutTokens,
                    *home(
                        first +
                            text("body") +
                            "," +
                            bar(
                                "header",
                                "top",
                                """{ "top": 26, "left": 0, "right": 0, "bottom": 700 }""",
                            ),
                    ),
                )
            generated.drawingViolations
                .map { it.message }
                .distinct()
                .shouldContainExactly(
                    "`header` has an absolute position 26 from the top of the board, without a token: pin it at the top of the board, in a board with padding tokens for its layers, or place it with the layout"
                )
            // Only the bar is a box, at its edge, and the rest of the screen is drawn
            with(generated.files.getValue("HomeScreen.kt")) {
                shouldContain(
                    "Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {"
                )
                shouldContain("name = \"header\",\n")
                shouldNotContain("name = \"Home")
                shouldContain("text = body,")
            }
        }
    }

    @Test
    fun `a bar inset in the middle of the content is a violation and the screen is drawn 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *home(
                    text("body") +
                        "," +
                        inset("bottom inset") +
                        "," +
                        text("more") +
                        "," +
                        bar(
                            "tabs",
                            "bottom",
                            """{ "top": 700, "left": 0, "right": 0, "bottom": 0 }""",
                        ),
                    root = """"layoutItemVSizing": "auto",""",
                ),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`bottom inset` is a bar inset away from the start and the end of the content of a screen with bars pinned over it: put it first or last in the content, under or over its bars"
            )
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("text = body,")
            shouldContain("text = more,")
            shouldContain("padding(paddingValues = bars)")
            shouldNotContain("name = \"")
        }
    }

    @Test
    fun `a copy with a hidden layer that its component does not have any more is drawn 1`() {
        fun screen(hidden: Boolean): PenpotGeneratedScreens =
            generate(
                *home(
                    """
                    {
                      "name": "save", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                      "copy": { "component": "Inputs / button", "group": "Inputs" },
                      "children": [
                        { "name": "label", "type": "text", "text": "Save" },
                        { "name": "mark", "type": "frame", "unresolved": true, "hidden": $hidden }
                      ]
                    }
                    """
                )
            )
        for (hidden: Boolean in listOf(true, false)) {
            val generated: PenpotGeneratedScreens = screen(hidden)
            generated.drawingViolations
                .first()
                .message
                .shouldContain(
                    "`save` has layers that aren't in `Inputs / button` anymore (`mark`…)"
                )
            with(generated.files.getValue("HomeScreen.kt")) {
                val box = "name = \"Inputs / button\""
                if (hidden) shouldNotContain(box) else shouldContain(box)
                if (hidden) shouldContain("label = label,") else shouldNotContain("label = label,")
            }
        }
    }

    @Test
    fun `a layer made again in its component is the one with its name 1`() {
        fun copy(layer: String, extra: String = ""): String =
            """
            {
              "name": "save", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Inputs / button", "group": "Inputs" },
              "children": [{ "name": "$layer", "type": "text", "text": "Save" $extra }]
            }
            """
        fun screen(main: String): PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(copy("label", """, "unresolved": true""")).joinToString()}],
                            "components": { "Inputs / button": [${copy(main)}] }, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = buttonApis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        for ((main: String, isDrawn: Boolean) in listOf("label" to true, "title" to false)) {
            val generated: PenpotGeneratedScreens = screen(main)
            // It is told in both
            generated.drawingViolations
                .first()
                .message
                .shouldContain("aren't in `Inputs / button` anymore")
            with(generated.files.getValue("HomeScreen.kt")) {
                val box = "name = \"Inputs / button\""
                if (isDrawn) shouldNotContain(box) else shouldContain(box)
            }
        }
    }

    @Test
    fun `a copy of a variant without a slot draws nothing in it 1`() {
        val apis: Map<String, PenpotComponentApi> =
            mapOf(
                "Cards / step" to
                    PenpotComponentApi(
                        penpotName = "Cards / step",
                        function = "Step",
                        typeParameters = emptyList(),
                        parameters =
                            listOf(
                                PenpotComponentParameter(
                                    name = "state",
                                    type = "StepState",
                                    kind = PenpotComponentParameter.Kind.Variant,
                                    content = PenpotParameterContent.Variant("state"),
                                    doc = "the `state` variant.",
                                    hasDefault = false,
                                ),
                                PenpotComponentParameter(
                                    name = "live",
                                    type = "@Composable () -> Unit",
                                    kind = PenpotComponentParameter.Kind.Slot,
                                    content =
                                        PenpotParameterContent.Slot("live", takes = emptyList()),
                                    doc = "the content of `live`, a copy of `Inputs / chip`.",
                                    hasDefault = false,
                                ),
                            ),
                        iconFunction = "SampleIcon",
                        itemIcons = emptyMap(),
                        variants =
                            mapOf(
                                "state" to
                                    PenpotComponentVariant(
                                        enum = "StepState",
                                        entries = mapOf("current" to "Current", "done" to "Done"),
                                    )
                            ),
                    )
            )
        val mains: String =
            """
            "Cards / step": [
              { "name": "step", "copy": { "properties": { "state": "current" } }, "children": [{ "name": "live", "copy": { "component": "Inputs / chip" } }] },
              { "name": "step", "copy": { "properties": { "state": "done" } }, "children": [] }
            ]
            """
        val boards: String =
            listOf("narrow", "wide").joinToString { width ->
                """
                {
                  "screen": "Trip", "width": "$width",
                  "root": {
                    "name": "Trip [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                    "children": [{
                      "name": "step", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                      "copy": { "component": "Cards / step", "group": "Cards", "properties": { "state": "done" } },
                      "children": []
                    }]
                  }
                }
                """
            }
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [$boards], "components": { $mains }, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        generated.files.getValue("TripScreen.kt").shouldContain("live = {},")
    }

    @Test
    fun `a copy of a component written by hand is a parameter of the screen 1`() {
        val boards: Array<String> =
            home(
                """
                {
                  "name": "route-map", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                  "copy": { "component": "Maps / route-map", "group": "Maps" }
                }
                """
            )
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${boards.joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = emptyMap(),
                    packageName = "com.example.design",
                    themeName = "Sample",
                    handWritten = setOf("Maps / route-map"),
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("    routeMap: @Composable () -> Unit,\n")
            shouldContain("        routeMap()\n")
            shouldContain(
                " * @param routeMap the content of `route-map`, a copy of `Maps / route-map`, which is written by hand.\n"
            )
        }
        // The design can't draw it, so the screen has no sample
        generated.lacks
            .first()
            .shouldContain("`route-map`, a copy of `Maps / route-map`, which is written by hand")
    }

    @Test
    fun `a copy written by hand in a slot of another copy is a parameter of the screen 1`() {
        fun generated(handWritten: Set<String>): PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """
                        { "screens": [${home(
                            """
                            {
                              "name": "places", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                              "copy": { "component": "Maps / map-card", "group": "Maps" },
                              "children": [{
                                "name": "map", "type": "frame",
                                "copy": { "component": "Maps / route-map", "group": "Maps" }
                              }]
                            }
                            """
                        ).joinToString()}], "components": {}, "images": {} }
                        """
                        ),
                    tokensJson = tokens,
                    apis =
                        mapOf(
                            "Maps / map-card" to
                                PenpotComponentApi(
                                    penpotName = "Maps / map-card",
                                    function = "MapCard",
                                    typeParameters = emptyList(),
                                    parameters =
                                        listOf(
                                            PenpotComponentParameter(
                                                name = "map",
                                                type = "@Composable () -> Unit",
                                                kind = PenpotComponentParameter.Kind.Slot,
                                                content =
                                                    PenpotParameterContent.Slot(
                                                        "map",
                                                        takes = emptyList(),
                                                    ),
                                                doc =
                                                    "the content of `map`, a copy of `Maps / route-map`.",
                                                hasDefault = false,
                                            )
                                        ),
                                    iconFunction = "SampleIcon",
                                    itemIcons = emptyMap(),
                                    variants = emptyMap(),
                                )
                        ),
                    packageName = "com.example.design",
                    themeName = "Sample",
                    handWritten = handWritten,
                )
                .generate()
        with(generated(handWritten = setOf("Maps / route-map"))) {
            drawingViolations.shouldBe(emptyList())
            files.getValue("HomeScreen.kt").shouldContain("map: @Composable () -> Unit,\n")
        }
        // One that the design should generate, and that isn't custom, is a fault
        generated(handWritten = emptySet())
            .drawingViolations
            .map { it.message }
            .toSet()
            .shouldBe(
                setOf("`places › map` is a copy of `Maps / route-map`, which isn't generated")
            )
    }

    @Test
    fun `a board that is a row of a menu and a column scrolls the column only 1`() {
        val generated: PenpotGeneratedScreens = menuRow(menu(PenpotFacts(PenpotFact.Navigation)))
        generated.drawingViolations.shouldBe(emptyList())
        val wide: String =
            generated.files.getValue("HomeScreen.kt").substringAfter("private fun HomeScreenWide(")
        // The menu is as high as the window, and scrolls only if it is higher than it
        wide.shouldContain(
            """
            |    Row(
            |        modifier = modifier
            |            .fillMaxSize(),
            |    ) {
            |        Column(
            |            modifier =
            |                Modifier
            |                    .fillMaxHeight()
            |                    .verticalScroll(rememberScrollState())
            |                    .height(IntrinsicSize.Min),
            |        ) {
            """
                .trimMargin()
        )
        // The header, fixed when scrolling, is over the scroll of the rest
        wide.shouldContain(
            """
            |        Column(
            |            modifier = Modifier
            |                .weight(1f)
            |                .fillMaxHeight(),
            |        ) {
            |            SampleBaseText(
            |                text = header,
            """
                .trimMargin()
        )
        wide.shouldContain(
            """
            |            Column(
            |                modifier = Modifier
            |                    .weight(1f)
            |                    .verticalScroll(rememberScrollState()),
            |            ) {
            |                SampleBaseText(
            |                    text = body,
            """
                .trimMargin()
        )
    }

    @Test
    fun `a bar pinned over the column beside a menu is over that column 1`() {
        fun dock(left: Int): String =
            bar("dock", "bottom", """{ "top": 1520, "left": $left, "right": 0, "bottom": 0 }""")
                .replaceFirst("{", "{ \"height\": 80,")
        val menu: String =
            menu(PenpotFacts(PenpotFact.Navigation)).replaceFirst("{", "{ \"width\": 240,")
        val generated: PenpotGeneratedScreens =
            menuRow(menu, pinned = listOf(dock(left = 240)), end = listOf(inset("space")))
        generated.drawingViolations.shouldBe(emptyList())
        generated.files
            .getValue("HomeScreen.kt")
            .substringAfter("private fun HomeScreenWide(")
            .shouldContain(
                """
                |        PenpotScreenBars(
                |            modifier = Modifier
                |                .weight(1f)
                |                .fillMaxHeight(),
                """
                    .trimMargin()
            )
        // The bar has another height than its space
        generated.notes
            .getValue(PenpotScreenNotes.Insets)
            .single()
            .shouldContain("`space` is 0 high")
        // Over the menu too, it isn't over the column
        menuRow(menu, pinned = listOf(dock(left = 100)), end = listOf(inset("space")))
            .drawingViolations
            .first()
            .message
            .shouldContain("`dock` is pinned over the menu of the screen too")
    }

    @Test
    fun `a board that is another row is a violation 1`() {
        menuRow(menu(PenpotFacts.None))
            .drawingViolations
            .first()
            .message
            .shouldContain("a row with a menu that is `navigation` first")
    }

    @Test
    fun `a board without a flex layout whose layers overlap stacks them in a box 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *hero(
                    pinned(
                        "label",
                        """"constraintsH": "left", "constraintsV": "bottom",""",
                        """{ "top": 236, "left": 0, "bottom": 0, "right": 320 }""",
                    ) +
                        "," +
                        pinned(
                            "badge",
                            """"constraintsH": "center", "constraintsV": "center",""",
                            """{ "top": 118, "left": 160, "bottom": 118, "right": 160 }""",
                        ) +
                        "," +
                        picture
                ),
            )
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            val picture: String =
                "Box(modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().fillMaxHeight()) {"
            val badge: String = "Box(modifier = Modifier.align(Alignment.Center)) {"
            val label: String = "Box(modifier = Modifier.align(Alignment.BottomStart)) {"
            shouldContain(picture)
            shouldContain(badge)
            shouldContain(label)
            // The bottom layer first, so the label is drawn over the picture
            indexOf(picture).shouldBeLessThan(indexOf(badge))
            indexOf(badge).shouldBeLessThan(indexOf(label))
            // As high as its token, or as its texts with a larger font
            shouldContain(".heightIn(min = SampleTheme.size.column)")
        }
    }

    @Test
    fun `a layer of a stacked board away from its edge is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *hero(
                    pinned(
                        "label",
                        """"constraintsH": "left", "constraintsV": "bottom",""",
                        """{ "top": 224, "left": 0, "bottom": 12, "right": 320 }""",
                    ) +
                        "," +
                        pinned(
                            "badge",
                            """"constraintsH": "scale", "constraintsV": "top",""",
                            """{ "top": 0, "left": 100, "bottom": 236, "right": 220 }""",
                        ) +
                        "," +
                        picture
                ),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactlyInAnyOrder(
                "`label` is 12 from the bottom of `hero`, without a token: pin it at the bottom, in a board with padding tokens for its layers",
                "`badge` scales with `hero`: pin it at an edge, at both edges or at the center",
            )
    }

    @Test
    fun `a board without a flex layout whose layers don't overlap is a violation 1`() {
        val generated: PenpotGeneratedScreens =
            generateWith(
                layoutTokens,
                *hero(
                    pinned(
                        "label",
                        "",
                        """{ "top": 0, "left": 0, "bottom": 236, "right": 320 }""",
                    ) +
                        "," +
                        pinned(
                            "badge",
                            "",
                            """{ "top": 0, "left": 200, "bottom": 236, "right": 120 }""",
                        )
                ),
            )
        generated.drawingViolations
            .map { it.message }
            .distinct()
            .shouldContainExactly(
                "`hero` has no flex layout: give it one, so its layers are placed by the layout"
            )
    }

    @Test
    fun `a copy with other radius tokens than its main passes its shape 1`() {
        val apis: Map<String, PenpotComponentApi> =
            mapOf(
                "Cards / cover" to
                    PenpotComponentApi(
                        penpotName = "Cards / cover",
                        function = "Cover",
                        typeParameters = emptyList(),
                        parameters =
                            listOf(
                                PenpotComponentParameter(
                                    name = "shape",
                                    type = "Shape",
                                    kind = PenpotComponentParameter.Kind.Style,
                                    content = PenpotParameterContent.Other,
                                    doc = "the shape of its corners.",
                                    hasDefault = true,
                                )
                            ),
                        iconFunction = "SampleIcon",
                        itemIcons = emptyMap(),
                        variants = emptyMap(),
                    )
            )
        fun cover(name: String, radius: String): String =
            """
            {
              "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / cover", "group": "Cards" },
              "appliedTokens": { "r1": "$radius", "r2": "$radius", "r3": "$radius", "r4": "$radius" }
            }
            """
        val main: String =
            """{ "appliedTokens": { "r1": "radius.xl", "r2": "radius.xl", "r3": "radius.xl", "r4": "radius.xl" } }"""
        val tokens: String =
            layoutTokens.replace(
                """"radius": { "xl"""",
                """"radius": { "none": { "${'$'}type": "borderRadius", "${'$'}value": "0" }, "xl"""",
            )
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(cover("flat", "radius.none") + "," + cover("rounded", "radius.xl")).joinToString()}], "components": { "Cards / cover": [$main] }, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("shape = RoundedCornerShape(size = SampleTheme.radius.none),")
            shouldNotContain("shape = RoundedCornerShape(size = SampleTheme.radius.xl),")
        }
    }

    @Test
    fun `a copy with another fill token than its main passes its container color 1`() {
        val apis: Map<String, PenpotComponentApi> =
            mapOf(
                "Cards / row" to
                    PenpotComponentApi(
                        penpotName = "Cards / row",
                        function = "Row",
                        typeParameters = emptyList(),
                        parameters =
                            listOf(
                                PenpotComponentParameter(
                                    name = "containerColor",
                                    type = "Color",
                                    kind = PenpotComponentParameter.Kind.Style,
                                    content = PenpotParameterContent.Other,
                                    doc = "the color of the background.",
                                    hasDefault = true,
                                )
                            ),
                        iconFunction = "SampleIcon",
                        itemIcons = emptyMap(),
                        variants = emptyMap(),
                    )
            )
        fun row(name: String, fill: String): String =
            """
            {
              "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / row", "group": "Cards", "properties": { "tone": "quiet" } },
              "fills": 1, "appliedTokens": { "fill": "$fill" }
            }
            """
        fun main(tone: String, fill: String): String =
            """
            {
              "fills": 1, "appliedTokens": { "fill": "$fill" },
              "copy": { "properties": { "tone": "$tone" } }
            }
            """
        // The color of another variant is not the one of the copy
        val mains: String = main("quiet", "color.surface") + "," + main("loud", "color.background")
        val tokens: String =
            layoutTokens.replace(
                """"color": { "surface"""",
                """"color": { "background": { "${'$'}type": "color", "${'$'}value": "#f2f6f8" }, "surface"""",
            )
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(row("tinted", "color.background") + "," + row("plain", "color.surface")).joinToString()}], "components": { "Cards / row": [$mains] }, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("containerColor = SampleTheme.color.background,")
            shouldNotContain("containerColor = SampleTheme.color.surface,")
        }
    }

    @Test
    fun `an optional slot gives its colors only in the variants that have them 1`() {
        fun api(
            component: String,
            function: String,
            vararg parameters: PenpotComponentParameter,
        ): PenpotComponentApi =
            PenpotComponentApi(
                penpotName = component,
                function = function,
                typeParameters = emptyList(),
                parameters = parameters.toList(),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                unspecified =
                    if (function == "Chip") emptyMap()
                    else
                        mapOf(
                            mapOf("tone" to "plain") to mapOf("status" to setOf("containerColor"))
                        ),
                variants =
                    if (function == "Chip") emptyMap()
                    else
                        mapOf(
                            "tone" to
                                PenpotComponentVariant(
                                    enum = "RowTone",
                                    entries = mapOf("plain" to "Plain", "band" to "Band"),
                                )
                        ),
            )
        val status =
            PenpotComponentParameter(
                name = "status",
                type = "(@Composable (containerColor: Color) -> Unit)?",
                kind = PenpotComponentParameter.Kind.OptionalSlot,
                content = PenpotParameterContent.Slot("status", takes = listOf("containerColor")),
                doc = "the content of `status`, a copy of `Cards / chip`.",
                hasDefault = true,
                default = "null",
            )
        val tone =
            PenpotComponentParameter(
                name = "tone",
                type = "RowTone",
                kind = PenpotComponentParameter.Kind.Variant,
                content = PenpotParameterContent.Variant("tone"),
                doc = "the `tone` variant.",
                hasDefault = false,
            )
        val color =
            PenpotComponentParameter(
                name = "containerColor",
                type = "Color",
                kind = PenpotComponentParameter.Kind.Style,
                content = PenpotParameterContent.Other,
                doc = "the color of the background.",
                hasDefault = true,
            )
        fun row(tone: String): String =
            """
            {
              "name": "$tone", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / row", "group": "Cards", "properties": { "tone": "$tone" } },
              "children": [{
                "name": "status", "type": "frame",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "copy": { "component": "Cards / chip", "group": "Cards" }
              }]
            }
            """
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(row("plain") + "," + row("band")).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis =
                        mapOf(
                            "Cards / row" to api("Cards / row", "Row", tone, status),
                            "Cards / chip" to api("Cards / chip", "Chip", color),
                        ),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            val (plain: String, band: String) =
                substringAfter("tone = RowTone.Plain,")
                    .substringBefore("tone = RowTone.Plain,")
                    .split("tone = RowTone.Band,")
            plain.shouldContain("status = { _ ->")
            plain.shouldNotContain("containerColor")
            band.shouldContain("status = { containerColor ->")
            band.shouldContain("containerColor = containerColor,")
        }
    }

    @Test
    fun `a list inside the items of another list has no type parameter of the screen 1`() {
        fun list(
            component: String,
            function: String,
            list: String,
            item: String,
        ): PenpotComponentApi {
            val type: String = "T" + list.replaceFirstChar(Char::uppercaseChar)
            return PenpotComponentApi(
                penpotName = component,
                function = function,
                typeParameters = listOf(type),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = list,
                            type = "List<$type>",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.ListItems("$list[]"),
                            doc = "the items of the `$list[]` list.",
                            hasDefault = false,
                        ),
                        PenpotComponentParameter(
                            name = item,
                            type = "@Composable ($type) -> Unit",
                            kind = PenpotComponentParameter.Kind.Slot,
                            content = PenpotParameterContent.ListItem("$list[]"),
                            doc = "an item of the `$list[]` list.",
                            hasDefault = false,
                        ),
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
            )
        }
        val apis: Map<String, PenpotComponentApi> =
            mapOf(
                "Cards / footer" to list("Cards / footer", "Footer", "columns", "column"),
                "Cards / footer-column" to
                    list("Cards / footer-column", "FooterColumn", "links", "link"),
            )
        val column: String =
            """
            {
              "name": "column", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / footer-column", "group": "Cards" },
              "children": [{
                "name": "links[]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                "children": [${text("About")}, ${text("Help")}]
              }]
            }
            """
        val footer: String =
            """
            {
              "name": "footer", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / footer", "group": "Cards" },
              "children": [{
                "name": "columns[]", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "children": [$column, $column]
              }]
            }
            """
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(footer).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis = apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.getValue("HomeScreen.kt")) {
            shouldContain("public fun <TColumns> HomeScreen(")
            shouldNotContain("TLinks")
        }
    }

    @Test
    fun `the items of a list have the values that their component gives them and not the hidden ones 1`() {
        val link: PenpotComponentApi =
            PenpotComponentApi(
                penpotName = "Inputs / link",
                function = "Link",
                typeParameters = emptyList(),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "label",
                            type = "String",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.Text("label"),
                            doc = "the text of `label`.",
                            hasDefault = false,
                        ),
                        PenpotComponentParameter(
                            name = "contentColor",
                            type = "Color",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.Other,
                            doc = "the color of the texts and icons, the design's by default.",
                            hasDefault = true,
                        ),
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
            )
        val column: PenpotComponentApi =
            PenpotComponentApi(
                penpotName = "Cards / footer-column",
                function = "FooterColumn",
                typeParameters = listOf("TLinks"),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "links",
                            type = "List<TLinks>",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.ListItems("links[]"),
                            doc = "the items of the `links[]` list.",
                            hasDefault = false,
                        ),
                        PenpotComponentParameter(
                            name = "link",
                            type = "@Composable (TLinks) -> Unit",
                            kind = PenpotComponentParameter.Kind.Slot,
                            content = PenpotParameterContent.ListItem("links[]"),
                            doc = "an item of the `links[]` list.",
                            hasDefault = false,
                        ),
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                itemCopies =
                    mapOf(
                        "link" to
                            mapOf(
                                "Inputs / link" to
                                    mapOf("contentColor" to PenpotCode("SampleTheme.color.muted"))
                            )
                    ),
                variants = emptyMap(),
            )
        fun item(label: String, hidden: Boolean = false): String =
            """
            {
              "name": "link", "type": "frame", "hidden": $hidden,
              "copy": { "component": "Inputs / link", "group": "Inputs" },
              "children": [{ "name": "label", "type": "text", "text": "$label" }]
            }
            """
        val footer: String =
            """
            {
              "name": "column", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / footer-column", "group": "Cards" },
              "children": [{
                "name": "links[]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                "children": [${item("About")}, ${item("Help")}, ${item("Option 3", hidden = true)}]
              }]
            }
            """
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(footer).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis = mapOf("Inputs / link" to link, "Cards / footer-column" to column),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.files.values.joinToString()) {
            shouldContain("label = \"About\",\n")
            shouldContain("contentColor = SampleTheme.color.muted,")
            shouldNotContain("Option 3")
        }
        generated.samples().shouldNotContain("val isNarrow: Boolean")

        // Each width has the items of its board
        val (narrow: String, wide: String) = home(footer)
        val byWidth: String =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [$narrow, ${wide.replace("Help", "Support")}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis = mapOf("Inputs / link" to link, "Cards / footer-column" to column),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
                .samples()
        byWidth.shouldContain("val isNarrow: Boolean = maxWidth < SampleTheme.breakpoint.wide")
        byWidth.substringAfter("links = if (isNarrow) ").let {
            it.substringBefore(" else ").shouldContain("label = \"Help\",")
            it.substringAfter(" else ").shouldContain("label = \"Support\",")
        }
    }

    @Test
    fun `each item of a list has its own link or says what it does, and one without is a fault 1`() {
        fun link(role: PenpotClickable): PenpotComponentApi =
            PenpotComponentApi(
                penpotName = "Inputs / link",
                function = "Link",
                typeParameters = emptyList(),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "label",
                            type = "String",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.Text("label"),
                            doc = "the text of `label`.",
                            hasDefault = false,
                        ),
                        click("onClick", PenpotParameterContent.Callback),
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
                facts = PenpotFacts(PenpotFact.Click(role)),
                isClicked = true,
            )
        val column: PenpotComponentApi =
            PenpotComponentApi(
                penpotName = "Cards / footer-column",
                function = "FooterColumn",
                typeParameters = listOf("TLinks"),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "links",
                            type = "List<TLinks>",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.ListItems("links[]"),
                            doc = "the items of the `links[]` list.",
                            hasDefault = false,
                        ),
                        PenpotComponentParameter(
                            name = "link",
                            type = "@Composable (TLinks) -> Unit",
                            kind = PenpotComponentParameter.Kind.Slot,
                            content = PenpotParameterContent.ListItem("links[]"),
                            doc = "an item of the `links[]` list.",
                            hasDefault = false,
                        ),
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
            )
        fun item(label: String, name: String): String =
            """
            {
              "name": "link", "type": "frame",
              "interactions": [${if (name == "answered") PenpotScreenLinks.interaction(PenpotDestination.Action()) else ""}],
              "copy": { "component": "Inputs / link", "group": "Inputs" },
              "children": [{ "name": "label", "type": "text", "text": "$label" }]
            }
            """
        fun generated(
            vararg items: String,
            role: PenpotClickable = PenpotClickable.Button,
        ): PenpotGeneratedScreens {
            val footer: String =
                """
                {
                  "name": "column", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                  "copy": { "component": "Cards / footer-column", "group": "Cards" },
                  "children": [{
                    "name": "links[]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                    "children": [${items.joinToString()}]
                  }]
                }
                """
            return PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(footer).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis = mapOf("Inputs / link" to link(role), "Cards / footer-column" to column),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        }
        generated(item("About", "answered"), item("Help", "answered"))
            .violations
            .filter { it.rule == PenpotScreenRule.Navigation && "goes nowhere" in it.message }
            .shouldBe(emptyList())
        generated(item("About", "answered"), item("Help", "plain"))
            .violations
            .map { it.message }
            .filter { "goes nowhere" in it }
            .also { it.size.shouldBe(1) }
            .single()
            .shouldContain("each item has its own")
        // A choice only changes the screen where it is
        fun unanswered(role: PenpotClickable): Int =
            generated(item("About", "plain"), item("Help", "plain"), role = role).violations.count {
                "goes nowhere" in it.message
            }
        listOf(PenpotClickable.Radio, PenpotClickable.Checkbox, PenpotClickable.Switch)
            .map(::unanswered)
            .shouldBe(listOf(0, 0, 0))
        unanswered(PenpotClickable.Button).shouldBe(2)
        // Tabs without any link are options too, and they are told in the report
        val tab: PenpotClickable = PenpotClickable.Tab
        unanswered(tab).shouldBe(0)
        generated(item("About", "plain"), item("Help", "plain"), role = tab)
            .tabChoices
            .size
            .shouldBe(1)
        generated(item("About", "answered"), item("Help", "plain"), role = tab)
            .violations
            .count { "goes nowhere" in it.message }
            .shouldBe(1)
    }

    @Test
    fun `the items of a list import what the values that their component gives them need 1`() {
        val shadow: String =
            "listOf(Shadow(radius = 18.dp, color = Color(0x99C8323C), offset = DpOffset(0.dp, 10.dp)))"
        val thumb: PenpotComponentApi =
            PenpotComponentApi(
                penpotName = "Media / thumb",
                function = "Thumb",
                typeParameters = emptyList(),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "shadows",
                            type = "List<Shadow>",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.Other,
                            doc = "the drop shadows, the top one first, the design's by default.",
                            hasDefault = true,
                            imports = setOf("androidx.compose.ui.graphics.shadow.Shadow"),
                        )
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
            )
        val gallery: PenpotComponentApi =
            PenpotComponentApi(
                penpotName = "Cards / gallery",
                function = "Gallery",
                typeParameters = listOf("TPhotos"),
                parameters =
                    listOf(
                        PenpotComponentParameter(
                            name = "photos",
                            type = "List<TPhotos>",
                            kind = PenpotComponentParameter.Kind.Value,
                            content = PenpotParameterContent.ListItems("photos[]"),
                            doc = "the items of the `photos[]` list.",
                            hasDefault = false,
                        ),
                        PenpotComponentParameter(
                            name = "photo",
                            type = "@Composable (TPhotos) -> Unit",
                            kind = PenpotComponentParameter.Kind.Slot,
                            content = PenpotParameterContent.ListItem("photos[]"),
                            doc = "an item of the `photos[]` list.",
                            hasDefault = false,
                        ),
                    ),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                itemCopies =
                    mapOf(
                        "photo" to
                            mapOf(
                                "Media / thumb" to
                                    mapOf(
                                        "shadows" to
                                            PenpotCode(
                                                code = shadow,
                                                imports =
                                                    setOf(
                                                        "androidx.compose.ui.graphics.Color",
                                                        "androidx.compose.ui.graphics.shadow.Shadow",
                                                        "androidx.compose.ui.unit.DpOffset",
                                                        "androidx.compose.ui.unit.dp",
                                                    ),
                                            )
                                    )
                            )
                    ),
                variants = emptyMap(),
            )
        val thumbCopy: String =
            """
            {
              "name": "photo", "type": "frame",
              "copy": { "component": "Media / thumb", "group": "Media" },
              "children": []
            }
            """
        val galleryCopy: String =
            """
            {
              "name": "gallery", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "copy": { "component": "Cards / gallery", "group": "Cards" },
              "children": [{
                "name": "photos[]", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "children": [$thumbCopy, $thumbCopy]
              }]
            }
            """
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${home(galleryCopy).joinToString()}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = layoutTokens,
                    apis = mapOf("Media / thumb" to thumb, "Cards / gallery" to gallery),
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBe(emptyList())
        with(generated.samples()) {
            shouldContain("shadows = $shadow,")
            shouldContain("import androidx.compose.ui.unit.DpOffset\n")
            shouldContain("import androidx.compose.ui.graphics.shadow.Shadow\n")
        }
    }
}
