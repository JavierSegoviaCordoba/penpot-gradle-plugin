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

    // region marks

    @Test
    fun `a click has a link or a mark, and else it is a fault that says what to write 1`() {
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
                    .filter { "goes nowhere" in it }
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
        orders(Button("pay @action")).navigation().filter { "goes nowhere" in it }.shouldBeEmpty()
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
                "Orders [narrow]: `row › pay` has `click: Payments`, which has " +
                    "`screen.state: Paid`, but the screen `Payments` has the states `Failed`"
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
            .shouldContain("click: Payments screen.state: Failed")
    }

    @Test
    fun `a screen that no click opens needs an entry or to be a state 1`() {
        val closed: Design = orders(Button("pay @action"), entry = "")
        closed
            .navigation()
            .shouldContain(
                "Orders: no click opens `Orders`: link a click to it in the prototype, or " +
                    "say `click: Orders` in the layer that opens it. If the app opens it from " +
                    "outside, say `screen.outside` in its board, and if it is a state of " +
                    "another screen, `screen.state`"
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
                "Refunds · Failed: it is a state of the screen `Refunds`, which no file of " +
                    "the design has: rename its board after the name of its screen, or say the " +
                    "one that it is a state of, as `screen.state: <screen>`"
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
                        "pay`" in it && "click" in it
                    }
                    .isNotEmpty()
                    .shouldBe(true)
            }
    }

    @Test
    fun `missing of a screen that exists says to use navigate 1`() {
        orders(Button("pay @missing: Payments"))
            .faults()
            .first { "click.missing: Payments" in it }
            .shouldContain("click: Payments")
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
        orders(Button("pay @missing: Refunds"))
            .generated()
            .violations
            .map { it.message }
            .shouldContain(
                "`pay` has `click.missing: Refunds`: the screen `Refunds` isn't drawn yet. Draw " +
                    "it and link the click, or let the build go on without it with " +
                    "`allowsMissing` in `screens {}` or `-Ppenpot.allowMissing=true`"
            )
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
                .filter { "goes nowhere" in it }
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

    // endregion

}
