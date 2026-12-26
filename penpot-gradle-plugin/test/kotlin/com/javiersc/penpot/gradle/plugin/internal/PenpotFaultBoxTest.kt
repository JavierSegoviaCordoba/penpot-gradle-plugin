package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** A part of the design with a fault is a box with its name, and the rest is generated. */
internal class PenpotFaultBoxTest {

    private val tag: Pair<String, PenpotComponentApi> =
        ScreenFixture.api(
            "Inputs / tag",
            ScreenFixture.parameter("label", "String", "the text of `label`."),
        )

    private val card: Pair<String, PenpotComponentApi> =
        ScreenFixture.api(
            "Lists / card",
            ScreenFixture.parameter("title", "String", "the text of `title`."),
            ScreenFixture.parameter(
                name = "action",
                type = "@Composable () -> Unit",
                doc = "the content of `action`, a copy of `Inputs / button`.",
                kind = PenpotComponentParameter.Kind.Slot,
            ),
        )

    private fun tagCopy(name: String, text: String): String =
        ScreenFixture.copy(name, "Inputs / tag", ScreenFixture.text("label", text))

    /** How many boxes the [code] draws. */
    private fun boxes(code: String): Int = Regex("""PenpotScreenFault\(""").findAll(code).count()

    @Test
    fun `a layer with a fault is a box and the ones around it are drawn 1`() {
        // A board whose layers have no layout, and don't overlap
        val broken: String =
            """
            {
              "name": "figures", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "width": 200, "height": 60,
              "children": [${tagCopy("inside", "Hidden")}]
            }
            """
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    tagCopy("first", "One"),
                    broken,
                    tagCopy("last", "Two"),
                ),
                tag,
            )
        // The check says the same faults as without the box
        generated.drawingViolations
            .map { it.rule }
            .distinct()
            .shouldContainExactly(PenpotScreenRule.Layout)
        generated.files.shouldContainKey("PenpotScreenFault.kt")
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("name = \"figures\"")
            // One in each width
            boxes(this).shouldBe(2)
            shouldContain("label = firstLabel,")
            shouldContain("label = lastLabel,")
            shouldNotContain("insideLabel")
        }
    }

    @Test
    fun `a component with a fault costs one box in the copy that has it and keeps its links 1`() {
        val button: String =
            ScreenFixture.copy(
                "action",
                "Inputs / button",
                ScreenFixture.text("label", "Pay"),
                more = ScreenFixture.link("Payment"),
            )
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.copy(
                        "order",
                        "Lists / card",
                        ScreenFixture.text("title", "Order"),
                        button,
                    ),
                ) + "," + ScreenFixture.screens("Payment", tagCopy("total", "$ 20")),
                tag,
                card,
                failed = setOf("Inputs / button"),
            )
        generated.drawingViolations
            .map { it.cause }
            .distinct()
            .shouldContainExactly("Inputs / button")
        generated.files.getValue("HomeScreen.kt").run {
            boxes(this).shouldBe(2)
            // The card around it is drawn, with its text and the box as its action
            shouldContain("Card(")
            shouldContain("title = title,")
            shouldContain("name = \"Inputs / button\"")
            shouldContain("\"Payment\" to")
        }
        generated.files
            .getValue("HomeScreenSample.kt")
            .shouldContain("navigate(PenpotScreenRoutes.PaymentScreen)")
        // The screen without a fault has no box
        boxes(generated.files.getValue("PaymentScreen.kt")).shouldBe(0)
    }

    @Test
    fun `a design without faults has no box 1`() {
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(ScreenFixture.screens("Home", tagCopy("first", "One")), tag)
        generated.drawingViolations.shouldBeEmpty()
        generated.files.shouldNotContainKey("PenpotScreenFault.kt")
        boxes(generated.files.getValue("HomeScreen.kt")).shouldBe(0)
    }

    @Test
    fun `a build that the users take is a release 1`() {
        listOf(
                ":app:assembleRelease",
                "bundleProductionRelease",
                "publish",
                "publishToMavenCentral",
                ":web:jsBrowserProductionWebpack",
            )
            .filterNot { isPenpotRelease(listOf("clean", it)) }
            .shouldBeEmpty()
        listOf("assembleDebug", ":release-notes:build", "check", "run", "jsBrowserDevelopmentRun")
            .filter { isPenpotRelease(listOf(it)) }
            .shouldBeEmpty()
        isPenpotRelease(emptyList()).shouldBe(false)
    }
}
