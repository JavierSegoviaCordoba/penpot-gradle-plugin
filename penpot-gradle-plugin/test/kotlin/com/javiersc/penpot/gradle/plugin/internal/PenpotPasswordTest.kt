package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The icon that shows and hides a password has no words, so who can't see it needs its name. */
class PenpotPasswordTest {

    @Test
    fun `the icon that shows the password says what it is 1`() {
        for (facts in listOf(PenpotFacts.None, PenpotFacts(PenpotFact.AccessibleName("Show it")))) {
            val generated: PenpotGeneratedComponents = generated("toggle visibility", facts)
            generated.drawingViolations.shouldBeEmpty()
            val file: String = generated.files.map { it.content }.first { "fun Password(" in it }
            file.shouldContain("    toggleVisibilityContentDescription: String? = null,\n")
            file.shouldContain(".accessibleName(toggleVisibilityContentDescription)")
            file.shouldContain("Modifier.toggleable(")
        }
    }

    @Test
    fun `an icon that nobody clicks has no name 1`() {
        generated("lock", PenpotFacts(PenpotFact.AccessibleName("Lock")))
            .drawingViolations
            .map { it.message }
            .shouldContain(
                "the copy `lock` has `accessibleName: Lock`, but it is a copy of an icon, which " +
                    "only takes `effects.spins`: remove the others"
            )
    }

    /** A password with a copy of an icon named [icon], that says the [facts]. */
    private fun generated(icon: String, facts: PenpotFacts): PenpotGeneratedComponents {
        val json =
            """
            {
              "components": {
                "Controls / password": [
                  {
                    "properties": {}, ${says(PenpotFact.Field(PenpotTextField.Password))},
                    "root": {
                      "name": "password", "type": "frame", "width": 300, "height": 40,
                      "layout": "flex", "layoutFlexDir": "row", "layoutItemVSizing": "auto",
                      "children": [
                        {
                          "name": "value", "type": "text", "text": "secret", "width": 260,
                          "height": 20, "growType": "auto-height",
                          "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                          "appliedTokens": { "fill": "color.text", "typography": "type.body" }
                        },
                        {
                          "name": "$icon", ${says(facts)}, "type": "frame",
                          "component": "Icons / eye", "componentKind": "icon",
                          "width": 20, "height": 20,
                          "colors": ["color.text"],
                          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto"
                        }
                      ]
                    }
                  }
                ]
              }
            }
            """
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                tokens = PenpotTokens.parse(PenpotShownLayersTest.Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
    }
}
