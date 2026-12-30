package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The variants of a copy that are chosen by the app, as the color of a status. */
internal class PenpotChosenVariantsTest {

    private fun chip(size: String, property: String): PenpotComponentParameter =
        PenpotComponentParameter(
            name = property,
            type = "Chip${size}Kind",
            kind = PenpotComponentParameter.Kind.Variant,
            content = PenpotParameterContent.Variant(property),
            doc = "the `$property` variant.",
            hasDefault = false,
        )

    private fun api(
        name: String,
        size: String,
        property: String = "kind",
        chosenByApp: Set<String> = emptySet(),
    ): PenpotComponentApi =
        ScreenFixture.api(
                name,
                chip(size, property),
                ScreenFixture.parameter("label", "String", PenpotParameterContent.Text("label")),
            )
            .second
            .copy(
                variants =
                    mapOf(
                        property to
                            PenpotComponentVariant(
                                "Chip${size}Kind",
                                mapOf("good" to "Good", "bad" to "Bad"),
                            )
                    ),
                facts = PenpotFacts(PenpotFact.Variants(chosenByApp = chosenByApp)),
            )

    private fun copy(
        name: String,
        component: String,
        kind: String,
        text: String,
        property: String = "kind",
    ): String =
        """
        {
          "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": {
            "component": "$component", "group": "Status", "properties": { "$property": "$kind" }
          },
          "children": [{ "name": "label", "type": "text", "text": "$text" }]
        }
        """

    /** The main of a chip, whose label [says] what it is. */
    private fun main(says: PenpotFact): String =
        """[{ "name": "chip", "type": "frame", "children": [
          { "name": "label", "type": "text", "text": "Paid", ${says(says)} }
        ] }]"""

    private fun generate(says: PenpotFact, vararg boards: String): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${boards.joinToString()}], "images": {}, "components": {
                      "Status / chip": ${main(says)}, "Status / tag": ${main(says)},
                      "Buttons / button": ${main(says)}
                    } }"""
                    ),
                tokensJson = ScreenFixture.Tokens,
                apis =
                    mapOf(
                        "Status / chip" to
                            api("Status / chip", "Small", chosenByApp = setOf("kind")),
                        "Status / tag" to
                            api("Status / tag", "Large", chosenByApp = setOf("kind"))
                                .copy(function = "Chip"),
                        "Buttons / button" to api("Buttons / button", "Small", "state"),
                    ),
                packageName = "com.example.design",
                themeName = "Sample",
                stringResources = PenpotResources("com.example.resources", "Res"),
            )
            .generate()

    private val chosen: PenpotFact = TextFacts.Chosen

    @Test
    fun `the app can change the variant of a copy whose component says it 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                chosen,
                ScreenFixture.screens(
                    "Order",
                    copy("state", "Status / chip", "bad", "−2.30 €"),
                    copy("payment", "Status / chip", "good", "Paid"),
                ),
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("OrderScreen.kt").run {
            shouldContain("stateKind: ChipSmallKind? = null,\n")
            shouldContain("kind = stateKind ?: ChipSmallKind.Bad,")
            shouldContain("kind = paymentKind ?: ChipSmallKind.Good,")
            shouldContain(
                "@param stateKind the `kind` of `state`, or null for the one of the design"
            )
        }
        generated.samples().shouldNotContain("stateKind")
    }

    @Test
    fun `each width keeps the variant that it draws 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                chosen,
                ScreenFixture.screen(
                    "Order",
                    "narrow",
                    copy("state", "Status / chip", "bad", "Paid"),
                ),
                ScreenFixture.screen(
                    "Order",
                    "wide",
                    copy("state", "Status / tag", "good", "Paid"),
                ),
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("OrderScreen.kt").run {
            shouldContain("kind = kind ?: ChipSmallKind.Bad,")
            shouldContain("kind = largeKind ?: ChipLargeKind.Good,")
        }
    }

    @Test
    fun `the variant of a component that says nothing is the one of the design 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                chosen,
                ScreenFixture.screens(
                    "Order",
                    copy("pay", "Buttons / button", "good", "Pay now", property = "state"),
                ),
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("OrderScreen.kt").run {
            shouldContain("state = ChipSmallKind.Good,")
            shouldNotContain("ChipSmallKind?")
        }
    }

    @Test
    fun `the app can change it whatever its text is 1`() {
        for (says: PenpotFact in listOf(TextFacts.Fixed, TextFacts.Data)) {
            generate(
                    says,
                    ScreenFixture.screens("Order", copy("state", "Status / chip", "bad", "Paid")),
                )
                .files
                .getValue("OrderScreen.kt")
                .shouldContain(" ?: ChipSmallKind.Bad,")
        }
    }
}
