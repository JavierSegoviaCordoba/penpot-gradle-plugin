package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Board
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Button
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Config
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Design
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.MainLabel
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Tokens
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.design
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.differences
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.file
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.home
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.library
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The links to the screens of other Penpot files, which a layer says. */
internal class PenpotScreenLinksTest {

    @Test
    fun `a link goes to a screen of any file as a link of the prototype 1`() {
        // The wide and the narrow boards of the screens are in files of any name
        val said: Design =
            design(
                file(
                    "Web 1",
                    Board(
                        "Orders [wide]",
                        Button(
                            "pay",
                            says = PenpotFacts(PenpotDestination.Screen("Payments · Card")),
                        ),
                    ),
                ),
                file(
                    "Phone 1",
                    Board(
                        "Orders [narrow]",
                        Button(
                            "pay",
                            says = PenpotFacts(PenpotDestination.Screen("Payments · Card")),
                        ),
                    ),
                ),
                file("Web 2", Board("Payments · Card [wide]", Button("done"))),
                file("Phone 2", Board("Payments · Card [narrow]", Button("done"))),
            )
        said.otherFaults().shouldBeEmpty()
        val screens: PenpotGeneratedScreens = said.generated()
        screens.generated.shouldBe(
            mapOf(
                "Orders" to listOf("narrow", "wide"),
                "Payments · Card" to listOf("narrow", "wide"),
            )
        )
        screens.links.shouldContainExactly("Orders: `pay` → `Payments · Card` ([narrow] [wide])")
        val native: PenpotGeneratedScreens =
            design(
                    file(
                        "All",
                        Board("Orders [wide]", Button("pay", "Payments · Card [wide]")),
                        Board("Orders [narrow]", Button("pay", "Payments · Card [narrow]")),
                        Board("Payments · Card [wide]", Button("done")),
                        Board("Payments · Card [narrow]", Button("done")),
                    )
                )
                .generated()
        differences(screens.files, native.files).shouldBeEmpty()
    }

    @Test
    fun `a board links in the prototype and the other one says it 1`() {
        val design: Design =
            design(
                file(
                    "Web",
                    Board("Orders [wide]", Button("pay", "Card [wide]")),
                    Board("Card [wide]", Button("done")),
                ),
                file(
                    "Phone 1",
                    Board(
                        "Orders [narrow]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Card"))),
                    ),
                ),
                file("Phone 2", Board("Card [narrow]", Button("done"))),
            )
        design.otherFaults().shouldBeEmpty()
        design.generated().links.shouldContain("Orders: `pay` → `Card` ([narrow] [wide])")
    }

    @Test
    fun `a link goes to a screen of another page of its file 1`() {
        fun orders(button: (width: String) -> Button): List<Board> =
            listOf("wide", "narrow").map { Board("Orders [$it]", button(it)) }
        val card: List<Board> =
            listOf("wide", "narrow").map { width ->
                Board("Card [$width]", Button("done", "Card · Receipt [$width]"))
            }
        val receipt: List<Board> =
            listOf("wide", "narrow").map { Board("Card · Receipt [$it]", Button("close")) }
        // The boards of a page have links of the prototype, and the ones of another page say it
        val said: Design =
            design(
                file(
                    "Shop",
                    orders { Button("pay", says = PenpotFacts(PenpotDestination.Screen("Card"))) },
                    card + receipt,
                )
            )
        said.otherFaults().shouldBeEmpty()
        val native: Design =
            design(file("Shop", orders { Button("pay", "Card [$it]") } + card + receipt))
        native.otherFaults().shouldBeEmpty()
        val screens: PenpotGeneratedScreens = said.generated()
        screens.links.shouldContainExactlyInAnyOrder(
            "Orders: `pay` → `Card` ([narrow] [wide])",
            "Card: `done` → `Card · Receipt` ([narrow] [wide])",
        )
        differences(screens.files, native.generated().files).shouldBeEmpty()
        design(
                file(
                    "Shop",
                    orders {
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Refunds")))
                    },
                    card + receipt,
                )
            )
            .otherFaults()
            .first()
            .shouldContain("no file of the design has a screen named `Refunds`")
    }

    @Test
    fun `a layer inside a copy and a hotspot have links too 1`() {
        val label: Design =
            home(
                Button(
                    "pay",
                    label = "label",
                    labelSays = PenpotFacts(PenpotDestination.Screen("Card")),
                )
            )
        label.otherFaults().shouldBeEmpty()
        label.generated().links.shouldContainExactly("Home: `pay` → `Card` ([narrow] [wide])")
        val hotspot: Design =
            home(Button("pay"), hotspot = PenpotFacts(PenpotDestination.Screen("Card")))
        hotspot.otherFaults().shouldBeEmpty()
        hotspot.generated().links.shouldBe(label.generated().links)
    }

    @Test
    fun `a layer of a main has a link 1`() {
        // The label of the main has the link, and Blueprint says it of the ones of its copies
        val inherited: Design =
            home(
                Button("pay", labelSays = PenpotFacts(PenpotDestination.Screen("Card"))),
                library = library(labelSays = PenpotFacts(PenpotDestination.Screen("Card"))),
            )
        inherited.otherFaults().shouldBeEmpty()
        inherited.generated().links.shouldContain("Home: `pay` → `Card` ([narrow] [wide])")
    }

    @Test
    fun `a main links the copies without a link of their own 1`() {
        val library: String =
            library(PenpotFacts(PenpotFact.Click(), PenpotDestination.Screen("Card")))
        val design: Design =
            home(
                Button("pay"),
                Button("back", says = PenpotFacts(PenpotDestination.Screen("Home"))),
                library = library,
            )
        design.otherFaults().shouldBeEmpty()
        design
            .generated()
            .links
            .shouldContainExactlyInAnyOrder(
                "Home: `pay` → `Card` ([narrow] [wide])",
                "Home: `back` → `Home` ([narrow] [wide])",
                "Card: `done` → `Card` ([narrow] [wide])",
            )
    }

    @Test
    fun `an overlay is a target with its kind or without it 1`() {
        listOf("Share", "Share (dialog)", "Share (sheet)").forEach { target ->
            val design: Design =
                design(
                    file(
                        "Home",
                        Board(
                            "Home [wide]",
                            Button(
                                "share",
                                says = PenpotFacts(PenpotDestination.Screen("$target")),
                            ),
                        ),
                        Board(
                            "Home [narrow]",
                            Button(
                                "share",
                                says = PenpotFacts(PenpotDestination.Screen("$target")),
                            ),
                        ),
                    ),
                    file(
                        "Overlays",
                        Board("Share (dialog) [wide]", Button("done")),
                        Board("Share (sheet) [narrow]", Button("done")),
                    ),
                )
            design.otherFaults().shouldBeEmpty()
            design
                .generated()
                .links
                .shouldContain("Home: `share` → `Share (overlay)` ([narrow] [wide])")
        }
    }

    @Test
    fun `a target that no file has is a fault of its layer 1`() {
        val fault = "`row › pay` has `click: %s`, which goes nowhere: no file of the design has a "
        home(Button("pay", says = PenpotFacts(PenpotDestination.Screen("Refunds"))))
            .otherFaults()
            .shouldContainExactly(
                listOf("narrow", "wide").map {
                    "Home [$it]: " +
                        fault.format("Refunds") +
                        "screen named `Refunds`: choose another one"
                }
            )
        // The code is generated, and the click only has no link
        home(Button("pay", says = PenpotFacts(PenpotDestination.Screen("Refunds"))))
            .generated()
            .run {
                // The target that nothing has fails a strict generation, as a fault of the links
                violations.map { it.rule }.distinct().shouldContain(PenpotScreenRule.Links)
                generated.keys.shouldBe(setOf("Card", "Home"))
                // Its fault is the target that nothing has, not a click that says nothing
                unlinked.shouldContainExactly("Card: `done` `onClick` ([narrow] [wide])")
            }
    }

    @Test
    fun `a target that lacks the suffix of a width is a fault that says it 1`() {
        design(
                file(
                    "Home",
                    Board(
                        "Home [wide]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Refunds"))),
                    ),
                    Board(
                        "Home [narrow]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Refunds"))),
                    ),
                ),
                file("Payments", Board("Refunds", Button("done"))),
            )
            .otherFaults()
            .first()
            .shouldBe(
                "Home [narrow]: `row › pay` has `click: Refunds`, which goes nowhere: the " +
                    "board `Refunds` of `Payments` isn't a screen: say its `screen` in Penpot " +
                    "Blueprint"
            )
    }

    @Test
    fun `a target with boards in two files is a fault that says them 1`() {
        design(
                file(
                    "Home",
                    Board(
                        "Home [wide]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Card"))),
                    ),
                    Board(
                        "Home [narrow]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Card"))),
                    ),
                ),
                file("Orders", Board("Card [wide]", Button("done"))),
                file(
                    "Payments",
                    Board("Card [wide]", Button("done")),
                    Board("Card [narrow]", Button("done")),
                ),
            )
            .otherFaults()
            .shouldContain(
                "Home [narrow]: `row › pay` has `click: Card`, which goes nowhere: there " +
                    "are several boards with that name, `Card [wide]` in `Orders` and `Card " +
                    "[wide]` in `Payments`, so rename one"
            )
    }

    @Test
    fun `a link of the prototype wins over the one that a layer says 1`() {
        fun both(target: String): Design =
            design(
                file(
                    "All",
                    Board(
                        "Home [wide]",
                        Button(
                            "pay",
                            "Card [wide]",
                            says = PenpotFacts(PenpotDestination.Screen("$target")),
                        ),
                    ),
                    Board(
                        "Home [narrow]",
                        Button(
                            "pay",
                            "Card [narrow]",
                            says = PenpotFacts(PenpotDestination.Screen("$target")),
                        ),
                    ),
                    Board("Card [wide]", Button("done")),
                    Board("Card [narrow]", Button("done")),
                )
            )
        both("Card").otherFaults().shouldBeEmpty()
        val other: Design = both("Home")
        other
            .otherFaults()
            .shouldContainExactly(
                listOf("narrow", "wide").map {
                    "Home [$it]: `pay` links to `Card` in the prototype and to `Home` with " +
                        "`click`, and the code goes to the first one: leave one"
                }
            )
        other.generated().run {
            drawingViolations.shouldBeEmpty()
            links.shouldContainExactly("Home: `pay` → `Card` ([narrow] [wide])")
        }
    }

    @Test
    fun `two links of a layer are a fault 1`() {
        home(
                Button(
                    "pay",
                    says =
                        PenpotFacts(
                            PenpotDestination.Screen("Card"),
                            PenpotDestination.Screen("Home"),
                        ),
                )
            )
            .otherFaults()
            .first()
            .shouldBe("Home [narrow]: `pay` links to `Card` and `Home`: leave one")
    }

    @Test
    fun `a link on a board is its click 1`() {
        val home: Design = home(Button("pay"), row = PenpotFacts(PenpotDestination.Screen("Card")))
        home.otherFaults().shouldBeEmpty()
        home.generated().links.shouldContain("Home: `row` → `Card` ([narrow] [wide])")
    }

    @Test
    fun `a board inside a main with a link is clicked as one with a click 1`() {
        fun component(name: String, more: String): String =
            """
            {
              "name": "header", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 40,
              "children": [
                {
                  "name": "$name", "type": "frame", "layout": "flex", "layoutFlexDir": "row", $more
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 40,
                  "children": [$MainLabel]
                }
              ]
            }
            """
        fun generated(name: String, more: String = ""): PenpotGeneratedComponents =
            components(
                """{ "components": { "Bars / header": [{ "root": ${component(name, more)} }] } }"""
            )
        val said: PenpotGeneratedComponents =
            generated("back", "${says(PenpotDestination.Screen("Home"))},")
        said.drawingViolations.shouldBeEmpty()
        val native: PenpotGeneratedComponents = generated("back", """"interactions": ["click"],""")
        fun files(components: PenpotGeneratedComponents): Map<String, String> =
            components.files.associate { it.fileName to it.content }
        differences(files(said), files(native)).shouldBeEmpty()
    }

    @Test
    fun `the notice of a screen under construction has the links to other files 1`() {
        val boards: List<String> =
            listOf("wide", "narrow").map { width ->
                """
                {
                  "screen": "Home", "width": "$width", "file": "Home", ${says(PenpotScreenFact.UnderConstruction)},
                  "root": {
                    "name": "Home [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                    "width": 390, "height": 844,
                    "children": [{
                      "name": "pay", "type": "frame", "width": 80, "height": 40,
                      "interactions": [${PenpotScreenLinks.interaction(PenpotDestination.Screen("Share"))}]
                    }]
                  }
                },
                {
                  "screen": "Share (${if (width == "wide") "dialog" else "sheet"})", "width": "$width",
                  "file": "Overlays", "root": { "name": "Share", "type": "frame" }
                }
                """
            }
        val notice =
            """
            {
              "name": "notice", "type": "frame",
              "copy": { "component": "Feedback / notice", ${says(PenpotFact.Notice)} },
              "children": [{
                "name": "destinations[]", "type": "frame",
                "children": [{
                  "name": "destination", "type": "frame", "copy": { "component": "Actions / button" },
                  "children": [{ "name": "label", "type": "text", "text": "Go" }]
                }]
              }]
            }
            """
        PenpotUnderConstruction.reduced(
                parsed(
                    """{ "screens": [${boards.joinToString()}], "notices": ["Feedback / notice"], "components": { "Feedback / notice": [$notice] } }"""
                )
            )
            .toString()
            .shouldContain(""""text":"Share"}],"interactions":[{"action":"navigate"""")
    }

    // region design

    private fun components(json: String): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                tokens = PenpotTokens.parse(Tokens),
                config = Config,
            )
            .generate()

    // endregion

}
