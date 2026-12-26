package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Every click goes to a screen or says why not, and every screen can be opened. */
internal class PenpotNavigationTest {

    // region marks

    @Test
    fun `a click has a link or a mark, and else it is a fault that says what to write 1`() {
        val design: Design = orders(Button("pay"))
        design
            .navigation()
            .shouldContain(
                "Orders: `pay` has no link nor mark in `[narrow]` and `[wide]`: link it in the " +
                    "prototype, or write in its name `@navigate: <screen>`, `@external: <where>`, " +
                    "`@missing` or `@action`"
            )
        design.generated().violations.map { it.rule }.shouldContain(PenpotScreenRule.Navigation)
    }

    @Test
    fun `each mark answers for its click 1`() {
        listOf(
                "pay @navigate: Payments",
                "pay @external: Bank",
                "pay @missing",
                "pay @missing: Refunds",
                "pay @action",
                "pay @action: sends the form",
            )
            .forEach { name ->
                orders(Button(name), allowMissing = true)
                    .navigation()
                    .filter { "has no link nor mark" in it }
                    .shouldBeEmpty()
            }
    }

    @Test
    fun `several marks in a name take the free text up to the next mark 1`() {
        val marks = PenpotLinkMarks("pay @navigate: Payments @state: Failed")
        marks.name.shouldBe("pay")
        marks.marks.shouldContainExactly("@navigate: Payments", "@state: Failed")
        PenpotLinkMarks("pay @action: sends the form @external: Bank")
            .marks
            .shouldContainExactly("@action: sends the form", "@external: Bank")
    }

    @Test
    fun `a mark of a click goes through a copy and its main alike 1`() {
        // On the copy, by its layer name
        orders(Button("pay @action"))
            .navigation()
            .filter { "no link nor mark" in it }
            .shouldBeEmpty()
        orders(Button("pay @navigate: Payments"))
            .generated()
            .links
            .shouldContainExactly("Orders: `pay` → `Payments` ([narrow] [wide])")
    }

    // endregion

    // region faults

    @Test
    fun `a state that its screen lacks says which ones it has 1`() {
        val design: Design =
            design(
                file(
                    "All",
                    Board("Orders [wide] @entry", Button("pay @navigate: Payments @state: Paid")),
                    Board("Orders [narrow] @entry", Button("pay @navigate: Payments @state: Paid")),
                    Board("Payments [wide]", Button("done @navigate: Orders")),
                    Board("Payments [narrow]", Button("done @navigate: Orders")),
                    Board("Payments · Failed [wide] @state", Button("retry @navigate: Orders")),
                    Board("Payments · Failed [narrow] @state", Button("retry @navigate: Orders")),
                )
            )
        design
            .faults()
            .filter { "Paid" in it }
            .shouldContain(
                "Orders [narrow]: `row › pay` has `@navigate: Payments`, which has `@state: Paid`, but the " +
                    "screen `Payments` has the states `Failed`"
            )
    }

    @Test
    fun `a state is told with the screen and its name, and a state board isn't a navigate target 1`() {
        design(
                file(
                    "All",
                    Board("Orders [wide] @entry", Button("pay @navigate: Payments · Failed")),
                    Board("Orders [narrow] @entry", Button("pay @navigate: Payments · Failed")),
                    Board("Payments [wide]", Button("done @navigate: Orders")),
                    Board("Payments [narrow]", Button("done @navigate: Orders")),
                    Board("Payments · Failed [wide] @state", Button("retry @navigate: Orders")),
                    Board("Payments · Failed [narrow] @state", Button("retry @navigate: Orders")),
                )
            )
            .faults()
            .first { "Failed" in it }
            .shouldContain("@navigate: Payments @state: Failed")
    }

    @Test
    fun `a screen that no click opens needs an entry or to be a state 1`() {
        val closed: Design = orders(Button("pay @action"), entry = "")
        closed
            .navigation()
            .shouldContain(
                "Orders: no click opens `Orders`: link a click to it in the prototype, or write " +
                    "`@navigate: Orders` in the name of the layer that opens it. If the app opens it " +
                    "from outside, mark its board as `Orders [wide] @entry`, and if it is a state of " +
                    "another screen, as `Orders [wide] @state`"
            )
        orders(Button("pay @action"), entry = " @entry")
            .navigation()
            .filter { "no click opens" in it }
            .shouldBeEmpty()
    }

    @Test
    fun `a state board whose screen doesn't exist is a fault 1`() {
        design(
                file(
                    "All",
                    Board("Orders [wide] @entry", Button("pay @action")),
                    Board("Orders [narrow] @entry", Button("pay @action")),
                    Board("Refunds · Failed [wide] @state", Button("retry @action")),
                    Board("Refunds · Failed [narrow] @state", Button("retry @action")),
                )
            )
            .navigation()
            .filter { "Refunds" in it }
            .shouldContain(
                "Refunds · Failed: it is a state of the screen `Refunds`, which no file of the design " +
                    "has: rename its board after the name of its screen, or write the one that " +
                    "it is a state of, as `@state: <screen>`"
            )
    }

    @Test
    fun `contradictory marks are a fault each 1`() {
        listOf(
                "pay @action @navigate: Payments",
                "pay @missing @navigate: Payments",
                "pay @external: Bank @action",
                "pay @missing @action",
            )
            .forEach { name ->
                orders(Button(name), allowMissing = true)
                    .faults()
                    .filter {
                        "pay`" in it && "@" in it
                    }
                    .isNotEmpty()
                    .shouldBe(true)
            }
    }

    @Test
    fun `missing of a screen that exists says to use navigate 1`() {
        orders(Button("pay @missing: Payments"))
            .faults()
            .first { "@missing: Payments" in it }
            .shouldContain("@navigate: Payments")
    }

    @Test
    fun `an external that leaves for good is only reported 1`() {
        val design: Design = orders(Button("pay @external: Bank"))
        design.navigation().filter { "Bank" in it }.shouldBeEmpty()
        design.generated().leaving.shouldContain("Orders: `pay` → `Bank`")
    }

    // endregion

    // region missing

    @Test
    fun `a missing screen fails, and with allow missing it is only in the report 1`() {
        val strict: Design = orders(Button("pay @missing: Refunds"))
        strict
            .generated()
            .violations
            .map { it.message }
            .shouldContain(strict.generated().violations.first { "Refunds" in it.message }.message)
        val allowed: Design = orders(Button("pay @missing: Refunds"), allowMissing = true)
        allowed
            .generated()
            .violations
            .filter { it.rule == PenpotScreenRule.Navigation }
            .filter { "Refunds" in it.message }
            .shouldBeEmpty()
        allowed.generated().missing.map { it.name }.shouldContainExactly("Refunds")
        allowed.generated().missing.single().clicks.shouldContainExactly("Orders: `pay`")
    }

    @Test
    fun `a missing screen is once in the report with all the clicks that ask for it 1`() {
        val design: Design =
            orders(
                Button("pay @missing: Refunds"),
                Button("cancel @missing: Refunds"),
                allowMissing = true,
            )
        design.generated().missing.single().clicks.size.shouldBe(2)
        design.checked().textReport().shouldContain("Missing screens")
    }

    @Test
    fun `the action text is the documentation of the callback 1`() {
        val code: String =
            orders(Button("pay @action: sends the form"))
                .generated()
                .files
                .values
                .joinToString("\n")
        code.shouldContain("sends the form.")
    }

    // endregion

    // region states

    @Test
    fun `the states that no click opens are told and they are never a fault 1`() {
        val design: Design =
            design(
                file(
                    "All",
                    Board("Orders [wide] @entry", Button("pay @navigate: Payments")),
                    Board("Orders [narrow] @entry", Button("pay @navigate: Payments")),
                    Board("Payments [wide]", Button("done @navigate: Orders")),
                    Board("Payments [narrow]", Button("done @navigate: Orders")),
                    Board("Payments · Failed [wide] @state", Button("done @navigate: Orders")),
                    Board("Payments · Failed [narrow] @state", Button("done @navigate: Orders")),
                )
            )
        design.generated().closedStates.shouldContainExactly("Payments · Failed")
        design.navigation().shouldBeEmpty()
        design.checked().textReport().shouldNotContain("Payments · Failed (")
    }

    @Test
    fun `a state that lost a link of its screen is a fault 1`() {
        design(
                file(
                    "All",
                    Board("Orders [wide] @entry", Button("pay @navigate: Payments")),
                    Board("Orders [narrow] @entry", Button("pay @navigate: Payments")),
                    Board("Payments [wide]", Button("done @navigate: Orders")),
                    Board("Payments [narrow]", Button("done @navigate: Orders")),
                    Board("Payments · Failed [wide] @state", Button("done")),
                    Board("Payments · Failed [narrow] @state", Button("done")),
                )
            )
            .navigation()
            .any { "Payments · Failed" in it && "the same layer of `Payments`" in it }
            .shouldBe(true)
    }

    @Test
    fun `a state that hides a layer doesn't need the link that it has in its screen 1`() {
        fun isTold(isLabelHidden: Boolean): Boolean {
            val linked = Button("done", label = "label @navigate: Orders")
            val lost = Button("done", isLabelHidden = isLabelHidden)
            return design(
                    file(
                        "All",
                        Board("Orders [wide] @entry", Button("pay @navigate: Payments")),
                        Board("Orders [narrow] @entry", Button("pay @navigate: Payments")),
                        Board("Payments [wide]", linked),
                        Board("Payments [narrow]", linked),
                        Board("Payments · Failed [wide] @state", lost),
                        Board("Payments · Failed [narrow] @state", lost),
                    )
                )
                .navigation()
                .any { "Payments · Failed" in it && "the same layer of `Payments`" in it }
        }
        isTold(isLabelHidden = false).shouldBe(true)
        isTold(isLabelHidden = true).shouldBe(false)
    }

    // endregion

    // region variants

    /** `Lists / row` with a variant for each of [annotations], by its `mode`. */
    private fun row(vararg annotations: Pair<String, String?>): PenpotGeneratedComponents {
        fun variant(mode: String, annotation: String?): String =
            """
            {
              "properties": { "mode": "$mode" }, ${annotation?.let { """"annotation": "$it",""" }.orEmpty()}
              "root": {
                "name": "row", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 40,
                "children": [$MainLabel]
              }
            }
            """
        return PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """{ "components": { "Lists / row": [${annotations.joinToString { (mode, annotation) -> variant(mode, annotation) }}] } }"""
                    ),
                tokens = PenpotTokens.parse(Tokens),
                config = Config,
            )
            .generate()
    }

    @Test
    fun `a variant without clickable isn't clicked, and the others are 1`() {
        val generated: PenpotGeneratedComponents =
            row("link" to "@clickable: button", "plain" to null)
        generated.drawingViolations.shouldBeEmpty()
        val code: String = generated.files.joinToString("\n") { it.content }
        code.shouldContain("onClick")
        // The click is only in the variant that has it
        code.split("combinedClickable(").size.shouldBe(2)
    }

    @Test
    fun `no variant with clickable keeps the component as it was 1`() {
        row("link" to "@clickable: button", "plain" to "@clickable: button")
            .drawingViolations
            .shouldBeEmpty()
        row("link" to null, "plain" to null)
            .files
            .joinToString { it.content }
            .shouldNotContain("onClick")
    }

    @Test
    fun `variants clicked in different ways are a fault 1`() {
        row("link" to "@clickable: button", "tab" to "@clickable: tab")
            .drawingViolations
            .map { it.message }
            .single()
            .shouldContain("its variants are clicked in different ways")
    }

    // endregion

    // region under construction

    @Test
    fun `a screen under construction only answers for the clicks that it generates 1`() {
        fun clicks(marks: String): List<String> =
            design(
                    file(
                        "Orders",
                        Board("Orders [wide]$marks", Button("pay")),
                        Board("Orders [narrow]$marks", Button("pay")),
                    )
                )
                .navigation()
                .filter { "no link nor mark" in it }
        clicks(" @entry").size.shouldBe(1)
        // Only its navigation is drawn, and `pay` isn't part of it
        clicks(" @under-construction @entry").shouldBeEmpty()
    }

    // endregion

    // region items

    @Test
    fun `without allow missing, nothing generated changes for a design without the new marks 1`() {
        val code: Map<String, String> =
            design(
                    file(
                        "All",
                        Board("Orders [wide]", Button("pay", "Payments [wide]")),
                        Board("Orders [narrow]", Button("pay", "Payments [narrow]")),
                        Board("Payments [wide]", Button("done", "Orders [wide]")),
                        Board("Payments [narrow]", Button("done", "Orders [narrow]")),
                    )
                )
                .generated()
                .files
        code.keys.shouldContain("OrdersScreen.kt")
    }

    // endregion

    // region design

    /** The lines of the generated [files] that the [others] don't have, and the other way round. */
    private fun differences(files: Map<String, String>, others: Map<String, String>): List<String> =
        (files.keys + others.keys).flatMap { file ->
            val lines: List<String> = files[file].orEmpty().lines()
            val otherLines: List<String> = others[file].orEmpty().lines()
            if (lines == otherLines) emptyList()
            else listOf(file) + (lines - otherLines.toSet()) + (otherLines - lines.toSet())
        }

    /** A copy of the button, by its layer name, that goes to the board [link] in the prototype. */
    private class Button(
        val name: String,
        val link: String? = null,
        /** The name of the label in the copy, null for the one of its main. */
        val label: String? = null,
        val isRenamed: Boolean = false,
        val isLabelHidden: Boolean = false,
    )

    private class Board(
        val name: String,
        vararg val buttons: Button,
        /** The name of a layer over the first button. */
        val hotspot: String? = null,
        /** The name of the board with the buttons. */
        val row: String = "row",
    )

    private class Design(
        val files: List<String>,
        val library: String,
        val allowsMissing: Boolean = false,
    ) {

        private val screens: String =
            PenpotScreensExtractor.extract(
                screenFiles = files.map { PenpotScreensExtractor.Source(it) },
                libraryFile = library,
                image = { ByteArray(0) },
            )

        private val design =
            PenpotDesign(
                tokens = Tokens,
                components = PenpotComponents.extract(library),
                screens = screens,
                config = Config,
                customMarks = emptySet(),
            )

        fun generated(): PenpotGeneratedScreens =
            design.screens(
                PenpotUnderConstruction.reduced(screens),
                design.components(),
                null,
                allowsMissing = allowsMissing,
            )

        fun checked(): PenpotCheckedDesign =
            PenpotDesignCheck.check(
                design,
                screens,
                hasStrings = false,
                allowsMissing = allowsMissing,
                tokens = { emptyList() },
            )

        /** Every fault of the check, as `Orders: message`. */
        fun faults(): List<String> = checked().faults.map { "${it.owner}: ${it.message}" }

        /** The faults of the navigation only. */
        fun navigation(): List<String> =
            checked()
                .faults
                .filter { it.rule == PenpotScreenRule.Navigation.name }
                .map { "${it.owner}: ${it.message}" }
    }

    private fun design(
        vararg files: String,
        library: String = library(),
        allowMissing: Boolean = false,
    ): Design = Design(files.toList(), library, allowMissing)

    /**
     * `Orders` with the [buttons], which opens `Payments` in another one; the `Orders` board has
     * [entry] after its width, as it is opened from outside.
     */
    private fun orders(
        vararg buttons: Button,
        entry: String = " @entry",
        allowMissing: Boolean = false,
    ): Design =
        design(
            file(
                "Orders",
                Board("Orders [wide]$entry", *buttons),
                Board("Orders [narrow]$entry", *buttons),
            ),
            file(
                "Payments",
                Board("Payments [wide] @entry", Button("done @action")),
                Board("Payments [narrow] @entry", Button("done @action")),
            ),
            allowMissing = allowMissing,
        )

    /** `Home`, with the [buttons], and `Card`, in another file. */
    private fun home(
        vararg buttons: Button,
        hotspot: String? = null,
        row: String = "row",
        library: String = library(),
    ): Design =
        design(
            file(
                "Home",
                Board("Home [wide]", *buttons, hotspot = hotspot, row = row),
                Board("Home [narrow]", *buttons, hotspot = hotspot, row = row),
            ),
            file(
                "Payments",
                Board("Card [wide]", Button("done")),
                Board("Card [narrow]", Button("done")),
            ),
            library = library,
        )

    private fun library(
        annotation: String = "@clickable: button",
        label: String = "label",
    ): String =
        """
        {
          "name": "Library",
          "data": {
            "components": {
              "c-button": {
                "name": "button", "path": "Actions", "annotation": "$annotation",
                "mainInstanceId": "m-button", "mainInstancePage": "p"
              }
            },
            "pagesIndex": { "p": { "name": "Library", "objects": {
              "$Root": { "shapes": ["m-button"] },
              "m-button": {
                "id": "m-button", "name": "button", "componentId": "c-button", "mainInstance": true,
                $Hugs, "shapes": ["m-label"]
              },
              "m-label": { "id": "m-label", "name": "$label", $Label }
            } } }
          }
        }
        """

    /** A Penpot file whose [boards] are in one page. */
    private fun file(name: String, vararg boards: Board): String = file(name, boards.toList())

    /** A Penpot file with the boards of each one of its [pages]. */
    private fun file(name: String, vararg pages: List<Board>): String {
        val indexed: String =
            pages
                .mapIndexed { index, boards -> """"p$index": ${page("Page $index", boards)}""" }
                .joinToString()
        return """{ "name": "$name", "data": { "pagesIndex": { $indexed } } }"""
    }

    private fun page(name: String, boards: List<Board>): String {
        val objects: List<String> = boards.flatMap { board ->
            val id: String = id(board.name)
            val copies: List<String> = board.buttons.indices.map { "$id-$it" }
            val hotspots: List<String> =
                listOfNotNull("$id-hotspot".takeIf { board.hotspot != null })
            listOf(
                """
                "$id": {
                  "id": "$id", "name": "${board.name}", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "fix", "layoutItemVSizing": "fix", "x": 0, "y": 0, "width": 390, "height": 844,
                  "shapes": [${(listOf("$id-row") + hotspots).joinToString { "\"$it\"" }}]
                }
                """,
                """
                "$id-row": {
                  "id": "$id-row", "name": "${board.row}", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 80,
                  "shapes": [${copies.joinToString { "\"$it\"" }}]
                }
                """,
                """
                "$id-hotspot": {
                  "id": "$id-hotspot", "name": "${board.hotspot}", "type": "rect", "layoutItemAbsolute": true,
                  "x": 0, "y": 0, "width": 10, "height": 10
                }
                """,
            ) +
                board.buttons.zip(copies).flatMap { (button, copy) ->
                    val link: String =
                        if (button.link == null) ""
                        else
                            """"interactions": [{ "eventType": "click", "actionType": "navigate", "destination": "${id(button.link)}" }],"""
                    val touched: String =
                        if (button.isRenamed) """"touched": ["name-group"],""" else ""
                    val hidden: String = if (button.isLabelHidden) """"hidden": true,""" else ""
                    listOf(
                        """
                        "$copy": {
                          "id": "$copy", "name": "${button.name}", "componentId": "c-button",
                          "shapeRef": "m-button", $link $Hugs, "shapes": ["$copy-label"]
                        }
                        """,
                        """
                        "$copy-label": {
                          "id": "$copy-label", "name": "${button.label ?: "label"}", "shapeRef": "m-label", $touched $hidden $Label
                        }
                        """,
                    )
                }
        }
        val shapes: String = boards.joinToString { "\"${id(it.name)}\"" }
        return """
            {
              "name": "$name",
              "objects": { "$Root": { "shapes": [$shapes] }, ${objects.joinToString()} }
            }
            """
    }

    private fun id(board: String): String = PenpotDesignJson.slug(board)

    // endregion

    private companion object {
        const val Root: String = "00000000-0000-0000-0000-000000000000"

        const val Hugs: String =
            """"type": "frame", "layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "auto",
            "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 40"""

        const val Label: String =
            """"type": "text", "growType": "auto-width", "layoutItemHSizing": "auto",
            "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 20,
            "appliedTokens": { "fill": "color.ink", "typography": "type.body" },
            "content": { "type": "root", "children": [{ "type": "paragraph", "children": [{ "text": "Go" }] }] }"""

        const val MainLabel: String =
            """
            {
              "name": "label", "type": "text", "text": "Go", "growType": "auto-width",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 20,
              "appliedTokens": { "fill": "color.ink", "typography": "type.body" }
            }
            """

        val Config =
            PenpotComponentsConfig(packageName = "com.example.design", themeName = "Sample")

        const val Tokens: String =
            """
            {
              "base": {
                "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "768" } },
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#102030" } },
                "type": {
                  "body": {
                    "${'$'}type": "typography",
                    "${'$'}value": {
                      "fontFamilies": ["Sample"], "fontSizes": "14", "fontWeights": "400",
                      "lineHeights": "1.4", "letterSpacing": "0"
                    }
                  }
                }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
