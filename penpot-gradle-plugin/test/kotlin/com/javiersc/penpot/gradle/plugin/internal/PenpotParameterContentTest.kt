package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** What a parameter gives to its component is data, which its documentation doesn't change. */
internal class PenpotParameterContentTest {

    @Test
    fun `each parameter of a component says what it gives 1`() {
        components()
            .apis
            .getValue(Card)
            .parameters
            .map { it.name to it.content }
            .shouldContainExactly(
                "photo" to PenpotParameterContent.Image("photo"),
                "onBackClick" to PenpotParameterContent.LayerClick("back"),
                "backContentDescription" to PenpotParameterContent.AccessibleName("back"),
            )
    }

    @Test
    fun `a screen is the same with another documentation of the parameters 1`() {
        val apis: Map<String, PenpotComponentApi> = components().apis
        val others: Map<String, PenpotComponentApi> = apis.mapValues { (_, api) ->
            api.copy(parameters = api.parameters.map { it.copy(doc = "the icon of `other`.") })
        }
        val files: Map<String, String> = screen(apis)
        files.getValue("HomeScreen.kt").shouldContain("backContentDescription = \"Back\"")
        screen(others).shouldBe(files)
    }

    @Test
    fun `an empty lambda has a name for each parameter of the slot 1`() {
        fun lambda(vararg takes: String): String =
            PenpotParameterContent.Slot("action", takes.toList()).emptyLambda
        lambda().shouldBe("{}")
        lambda("shape").shouldBe("{}")
        lambda("onClick", "shape").shouldBe("{ _, _ -> }")
    }

    private fun screen(apis: Map<String, PenpotComponentApi>): Map<String, String> =
        ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.copy(
                        "card",
                        Card,
                        ScreenFixture.row("back"),
                    ),
                ),
                *apis.toList().toTypedArray(),
            )
            .files

    private fun components(): PenpotGeneratedComponents =
        ComponentPicturesFixture.generate(
                ComponentPicturesFixture.component(
                    name = Card,
                    children = listOf(ComponentPicturesFixture.picture("photo"), Back),
                ),
            )
            .also { it.drawingViolations.shouldBeEmpty() }

    private companion object {
        const val Card: String = "Cards / trip"
        const val Back: String =
            """
            {
              "name": "back", "facts": [{ "type": "click" }],
              "type": "frame", "width": 64, "height": 64,
              "appliedTokens": { "width": "size.md", "height": "size.md" }, "children": []
            }
            """
    }
}
