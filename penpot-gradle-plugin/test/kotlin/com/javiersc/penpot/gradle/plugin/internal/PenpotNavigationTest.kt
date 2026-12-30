package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Board
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Button
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Config
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Design
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.MainLabel
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Tokens
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.design
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.file
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.orders
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Every click goes to a screen or says why not, and every screen can be opened. */
internal class PenpotNavigationTest {

    // region answers

    @Test
    fun `a click has a link or says what it does, and else it is a fault that says what to write 1`() {
        val design: Design = orders(Button("pay"))
        design
            .navigation()
            .shouldContain(
                "Orders: `pay` goes nowhere in `[narrow]` and `[wide]`: link it in the " +
                    "prototype, or say `click: <screen>`, `click.outside: <where>`, " +
                    "`click.missing` or `click.action`"
            )
        design.generated().violations.map { it.rule }.shouldContain(PenpotScreenRule.Navigation)
    }

    @Test
    fun `what a click says answers for it 1`() {
        listOf(
                PenpotDestination.Screen("Payments"),
                PenpotDestination.Outside("Bank"),
                PenpotDestination.Missing(),
                PenpotDestination.Missing("Refunds"),
                PenpotDestination.Action(),
                PenpotDestination.Action("sends the form"),
            )
            .forEach { destination ->
                orders(Button("pay", says = PenpotFacts(destination)), allowMissing = true)
                    .navigation()
                    .filter { "goes nowhere" in it }
                    .shouldBeEmpty()
            }
    }

    // endregion

    // region faults

    @Test
    fun `a state that its screen lacks says which ones it has 1`() {
        val design: Design =
            design(
                file(
                    "All",
                    Board(
                        "Orders [wide]",
                        Button(
                            "pay",
                            says = PenpotFacts(PenpotDestination.Screen("Payments", "Paid")),
                        ),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Orders [narrow]",
                        Button(
                            "pay",
                            says = PenpotFacts(PenpotDestination.Screen("Payments", "Paid")),
                        ),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Payments [wide]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                    ),
                    Board(
                        "Payments [narrow]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                    ),
                    Board(
                        "Payments · Failed [wide]",
                        Button("retry", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                        says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                    ),
                    Board(
                        "Payments · Failed [narrow]",
                        Button("retry", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                        says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                    ),
                )
            )
        design
            .faults()
            .filter { "Paid" in it }
            .shouldContain(
                "Orders [narrow]: `row › pay` has `click: Payments`, which goes " +
                    "to the state `Paid`, but the screen `Payments` has the states `Failed`"
            )
    }

    @Test
    fun `a screen that no click opens needs an entry or to be a state 1`() {
        val closed: Design =
            orders(
                Button("pay", says = PenpotFacts(PenpotDestination.Action())),
                says = PenpotFacts.None,
            )
        closed
            .navigation()
            .shouldContain(
                "Orders: no click opens `Orders`: link a click to it in the prototype, or " +
                    "say `click: Orders` in the layer that opens it. If the app opens it from " +
                    "outside, say `screen.outside` in its board, and if it is a state of " +
                    "another screen, `screen.state`"
            )
        orders(
                Button("pay", says = PenpotFacts(PenpotDestination.Action())),
                says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
            )
            .navigation()
            .filter { "no click opens" in it }
            .shouldBeEmpty()
    }

    @Test
    fun `a state board whose screen doesn't exist is a fault 1`() {
        design(
                file(
                    "All",
                    Board(
                        "Orders [wide]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Action())),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Orders [narrow]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Action())),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Refunds · Failed [wide]",
                        Button("retry", says = PenpotFacts(PenpotDestination.Action())),
                        says = PenpotFacts(PenpotScreenFact.State("Refunds", "Failed")),
                    ),
                    Board(
                        "Refunds · Failed [narrow]",
                        Button("retry", says = PenpotFacts(PenpotDestination.Action())),
                        says = PenpotFacts(PenpotScreenFact.State("Refunds", "Failed")),
                    ),
                )
            )
            .navigation()
            .filter { "Refunds" in it }
            .shouldContain(
                "Refunds · Failed: it is a state of the screen `Refunds`, which no file of " +
                    "the design has: say in `screen` the name of the one that it is a state of"
            )
    }

    @Test
    fun `a click that contradicts itself is a fault 1`() {
        listOf(
                PenpotFacts(PenpotDestination.Action(), PenpotDestination.Screen("Payments")),
                PenpotFacts(PenpotDestination.Missing(), PenpotDestination.Screen("Payments")),
                PenpotFacts(PenpotDestination.Outside("Bank"), PenpotDestination.Action()),
                PenpotFacts(PenpotDestination.Missing(), PenpotDestination.Action()),
            )
            .forEach { says ->
                orders(Button("pay", says = says), allowMissing = true)
                    .faults()
                    .filter {
                        "pay`" in it && "click" in it
                    }
                    .isNotEmpty()
                    .shouldBe(true)
            }
    }

    @Test
    fun `missing of a screen that exists says to use navigate 1`() {
        orders(Button("pay", says = PenpotFacts(PenpotDestination.Missing("Payments"))))
            .faults()
            .first { "click.missing: Payments" in it }
            .shouldContain("click: Payments")
    }

    @Test
    fun `an external that leaves for good is only reported 1`() {
        val design: Design =
            orders(Button("pay", says = PenpotFacts(PenpotDestination.Outside("Bank"))))
        design.navigation().filter { "Bank" in it }.shouldBeEmpty()
        design.generated().leaving.shouldContain("Orders: `pay` → `Bank`")
    }

    // endregion

    // region missing

    @Test
    fun `a missing screen fails, and with allow missing it is only in the report 1`() {
        orders(Button("pay", says = PenpotFacts(PenpotDestination.Missing("Refunds"))))
            .generated()
            .violations
            .map { it.message }
            .shouldContain(
                "`pay` has `click.missing: Refunds`: the screen `Refunds` isn't drawn yet. Draw " +
                    "it and link the click, or let the build go on without it with " +
                    "`allowsMissing` in `screens {}` or `-Ppenpot.allowMissing=true`"
            )
        val allowed: Design =
            orders(
                Button("pay", says = PenpotFacts(PenpotDestination.Missing("Refunds"))),
                allowMissing = true,
            )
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
                Button("pay", says = PenpotFacts(PenpotDestination.Missing("Refunds"))),
                Button("cancel", says = PenpotFacts(PenpotDestination.Missing("Refunds"))),
                allowMissing = true,
            )
        design.generated().missing.single().clicks.size.shouldBe(2)
        design.checked().textReport().shouldContain("Missing screens")
    }

    @Test
    fun `the action text is the documentation of the callback 1`() {
        val code: String =
            orders(Button("pay", says = PenpotFacts(PenpotDestination.Action("sends the form"))))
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
                    Board(
                        "Orders [wide]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Payments"))),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Orders [narrow]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Payments"))),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Payments [wide]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                    ),
                    Board(
                        "Payments [narrow]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                    ),
                    Board(
                        "Payments · Failed [wide]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                        says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                    ),
                    Board(
                        "Payments · Failed [narrow]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                        says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                    ),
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
                    Board(
                        "Orders [wide]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Payments"))),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Orders [narrow]",
                        Button("pay", says = PenpotFacts(PenpotDestination.Screen("Payments"))),
                        says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                    ),
                    Board(
                        "Payments [wide]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                    ),
                    Board(
                        "Payments [narrow]",
                        Button("done", says = PenpotFacts(PenpotDestination.Screen("Orders"))),
                    ),
                    Board(
                        "Payments · Failed [wide]",
                        Button("done"),
                        says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                    ),
                    Board(
                        "Payments · Failed [narrow]",
                        Button("done"),
                        says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                    ),
                )
            )
            .navigation()
            .any { "Payments · Failed" in it && "the same layer of `Payments`" in it }
            .shouldBe(true)
    }

    @Test
    fun `a state that hides a layer doesn't need the link that it has in its screen 1`() {
        fun isTold(isLabelHidden: Boolean): Boolean {
            val linked =
                Button(
                    "done",
                    label = "label",
                    labelSays = PenpotFacts(PenpotDestination.Screen("Orders")),
                )
            val lost = Button("done", isLabelHidden = isLabelHidden)
            return design(
                    file(
                        "All",
                        Board(
                            "Orders [wide]",
                            Button("pay", says = PenpotFacts(PenpotDestination.Screen("Payments"))),
                            says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                        ),
                        Board(
                            "Orders [narrow]",
                            Button("pay", says = PenpotFacts(PenpotDestination.Screen("Payments"))),
                            says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                        ),
                        Board("Payments [wide]", linked),
                        Board("Payments [narrow]", linked),
                        Board(
                            "Payments · Failed [wide]",
                            lost,
                            says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                        ),
                        Board(
                            "Payments · Failed [narrow]",
                            lost,
                            says = PenpotFacts(PenpotScreenFact.State("Payments", "Failed")),
                        ),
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

    /** `Lists / row` with a variant for each of the [modes], by what it says. */
    private fun row(vararg modes: Pair<String, PenpotFacts>): PenpotGeneratedComponents {
        fun variant(mode: String, says: PenpotFacts): String =
            """
            {
              "properties": { "mode": "$mode" }, ${says(says)},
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
                        """{ "components": { "Lists / row": [${modes.joinToString { (mode, says) -> variant(mode, says) }}] } }"""
                    ),
                tokens = PenpotTokens.parse(Tokens),
                config = Config,
            )
            .generate()
    }

    @Test
    fun `a variant without clickable isn't clicked, and the others are 1`() {
        val generated: PenpotGeneratedComponents =
            row("link" to PenpotFacts(PenpotFact.Click()), "plain" to PenpotFacts.None)
        generated.drawingViolations.shouldBeEmpty()
        val code: String = generated.files.joinToString("\n") { it.content }
        code.shouldContain("onClick")
        // The click is only in the variant that has it
        code.split("combinedClickable(").size.shouldBe(2)
    }

    @Test
    fun `no variant with clickable keeps the component as it was 1`() {
        row("link" to PenpotFacts(PenpotFact.Click()), "plain" to PenpotFacts(PenpotFact.Click()))
            .drawingViolations
            .shouldBeEmpty()
        row("link" to PenpotFacts.None, "plain" to PenpotFacts.None)
            .files
            .joinToString { it.content }
            .shouldNotContain("onClick")
    }

    @Test
    fun `variants clicked in different ways are a fault 1`() {
        row(
                "link" to PenpotFacts(PenpotFact.Click()),
                "tab" to PenpotFacts(PenpotFact.Click(PenpotClickable.Tab)),
            )
            .drawingViolations
            .map { it.message }
            .single()
            .shouldContain("its variants are clicked in different ways")
    }

    // endregion

    // region under construction

    @Test
    fun `a screen under construction only answers for the clicks that it generates 1`() {
        fun clicks(vararg says: PenpotFact): List<String> =
            design(
                    file(
                        "Orders",
                        Board("Orders [wide]", Button("pay"), says = PenpotFacts(*says)),
                        Board("Orders [narrow]", Button("pay"), says = PenpotFacts(*says)),
                    )
                )
                .navigation()
                .filter { "goes nowhere" in it }
        clicks(PenpotScreenFact.OpenedFromOutside()).size.shouldBe(1)
        // Only its navigation is drawn, and `pay` isn't part of it
        clicks(PenpotScreenFact.UnderConstruction, PenpotScreenFact.OpenedFromOutside())
            .shouldBeEmpty()
    }

    // endregion

    // region items

    @Test
    fun `without allow missing, nothing generated changes for a design that says nothing 1`() {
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

    // endregion

}
