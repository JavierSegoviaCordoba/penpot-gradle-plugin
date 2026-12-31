package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The system draws its bars, so what a component draws in one is only for the eyes. */
class PenpotSystemBarComponentsTest {

    @Test
    fun `a bar of the system isn't generated nor checked, whatever it draws 1`() {
        for (bar: PenpotSystemBar in PenpotSystemBar.entries) {
            val generated: PenpotGeneratedComponents = generated(says(PenpotFact.SystemBar(bar)))
            generated.violations.shouldBeEmpty()
            generated.generated.shouldBeEmpty()
            generated.systemBars.shouldContainExactly("System / bar")
            generated
                .textReport()
                .shouldContain("Not generated, as the system draws them: 1\n- System / bar")
        }
    }

    @Test
    fun `the same drawing in any other component is a violation 1`() {
        val generated: PenpotGeneratedComponents = generated(says(PenpotFact.Navigation))
        generated.systemBars.shouldBeEmpty()
        generated.violations.map { it.component }.distinct().shouldContainExactly("System / bar")
    }

    private fun generated(says: String): PenpotGeneratedComponents {
        val json =
            """
            {
              "components": {
                "System / bar": [
                  {
                    "properties": {},
                    $says,
                    "root": {
                      "name": "root", "type": "frame", "width": 390, "height": 62,
                      "fills": [{ "fillColor": "#000000", "fillOpacity": 1 }]
                    }
                  }
                ]
              },
              "images": {}
            }
            """
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                drawings = PenpotComponents.parseDrawings(json),
                tokens = PenpotTokens.parse("{}"),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
    }
}
