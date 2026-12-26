package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal class PenpotTestStatesTest {

    private fun main(component: String, vararg properties: Pair<String, String>): String {
        val values: String = properties.joinToString { (name, value) -> "\"$name\": \"$value\"" }
        val variant: String = if (values.isEmpty()) "" else ", \"properties\": { $values }"
        return """
            { "name": "$component", "type": "frame", "width": 80.004, "height": 31.5, "showContent": true,
              "copy": { "component": "$component", "group": "Inputs"$variant },
              "children": [{ "name": "label", "type": "text", "text": "Jane Doe" }] }
            """
    }

    private val components: String =
        """
        { "components": {}, "copies": {
          "Inputs / tag": [
            ${main("Inputs / tag", "size" to "lg", "state" to "hover")},
            ${main("Inputs / tag", "size" to "sm", "state" to "hover")}
          ],
          "Inputs / draft": [${main("Inputs / draft")}],
          "Icons / icon": [
            ${main("Icons / icon", "name" to "home", "color" to "default")},
            ${main("Icons / icon", "name" to "home", "color" to "error")},
            ${main("Icons / icon", "name" to "star", "color" to "default")},
            ${main("Icons / icon", "name" to "star", "color" to "error")}
          ]
        } }
        """

    @Test
    fun `each variant is a state with its own picture 1`() {
        val states: List<PenpotTestState> =
            PenpotTestStates.of(components, setOf("Inputs / tag", "Inputs / other"))
        states
            .map { it.picture }
            .shouldContainExactly(
                "inputs/tag/size-lg-state-hover.png",
                "inputs/tag/size-sm-state-hover.png",
            )
        PenpotTestStates.of(components, setOf("Inputs / draft")).single().label.shouldBe("default")
    }

    @Test
    fun `a drawing has each value once and not every pair 1`() {
        PenpotTestStates.eachValue(PenpotTestStates.of(components, setOf("Icons / icon")))
            .map { it.label }
            .shouldContainExactly(
                "name home, color default",
                "name home, color error",
                "name star, color default",
            )
    }

    @Test
    fun `the board of a state is as big as its component and has its data 1`() {
        val states: List<PenpotTestState> = PenpotTestStates.of(components, setOf("Inputs / tag"))
        val screens =
            Json.parseToJsonElement(PenpotTestStates.screens(components, states)) as JsonObject
        val root: JsonObject = screens.objects("screens").first().child("root")!!
        root.double("width").shouldBe(80.0)
        root.double("height").shouldBe(32.0)
        val copy: JsonObject = root.objects("children").single()
        copy.string("layoutItemHSizing").shouldBe("fill")
        copy.child("copy")!!.child("properties")!!.string("size").shouldBe("lg")
        copy.objects("children").single().string("text").shouldBe("Jane Doe")
        copy.string("layoutItemVSizing").shouldBe("fill")
        // Without a scroll, which would cut its shadow
        root.flag(PenpotTestStates.StateKey).shouldBe(true)
    }

    @Test
    fun `the samples of a kind have their own package and the program draws them 1`() {
        val code =
            PenpotTestCode(
                PenpotTestConfig(
                    packageName = "com.example.design",
                    theme = "com.example.design.TestTheme",
                )
            )
        code.packageOf("components").shouldBe("com.example.design.testing.components")
        code
            .testOf("components", "Inputs / tag")
            .shouldBe("com.example.design.testing.components.InputsTagTest")
        code
            .samples(mapOf("A.kt" to "package com.example.design\n\nimport a.b\n"), "components")
            .getValue("A.kt")
            .shouldBe(
                "package com.example.design.testing.components\n\nimport com.example.design.*\n\nimport a.b\n"
            )
        shouldThrow<PenpotGenerationException> {
            code.samples(mapOf("A.kt" to "package other\n"), "components")
        }
        val (name: String, program: String) = code.support(listOf("screens", "components"))
        name.shouldBe("PenpotTesting.kt")
        program.shouldContain("\"components\" -> componentsCase(sample, width)")
        program.shouldContain("\"screens\" -> screensCase(sample, width)")
        program.shouldContain("else -> TestTheme { content() }")
        code.cases("components").second.shouldContain("Modifier.padding(48.dp)")
        code.cases("screens").second.shouldNotContain("padding")
    }
}
