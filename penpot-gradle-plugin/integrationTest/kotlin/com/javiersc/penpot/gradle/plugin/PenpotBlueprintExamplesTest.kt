package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The words without a key that Penpot Blueprint has in other languages, as the examples. */
internal class PenpotBlueprintExamplesTest : GradleProjectTest() {

    private val design =
        BlueprintVersion(
            mapOf(
                SampleFileId to UnderConstructionFiles.library().withTokens(),
                ScreensFileId to UnderConstructionFiles.linked("Screens") { true },
            )
        )

    /** What is generated with the [strings], with the label of the links as data if [isData]. */
    private fun generated(
        vararg strings: Pair<String, String>,
        isData: Boolean = true,
    ): Map<String, String> {
        val label: Map<String, String> =
            if (isData) mapOf("text" to """{"kind": "data", "name": "label"}""") else emptyMap()
        val files: Map<String, String> =
            design.files(
                data = mapOf("languages" to """["en", "es"]""") + strings,
                more = mapOf("link-label" to label),
            )
        return blueprintGeneration(files)
    }

    private fun Map<String, String>.samples(): String = filterKeys {
        it.endsWith("Sample.kt")
    }
        .values
        .joinToString("\n")

    @Test
    fun `an example with a string of the same words is drawn in each language 1`() {
        val generated = generated("string:example.back" to """{"en": "Back", "es": "Volver"}""")
        generated.samples().shouldContain("penpotString(Res.string.example_back)")
        generated.samples().shouldNotContain("backLabel = \"Back\"")
        generated
            .getValue("resources/values/strings.xml")
            .shouldContain("<string name=\"example_back\">Back</string>")
        generated
            .getValue("resources/values-es/strings.xml")
            .shouldContain("<string name=\"example_back\">Volver</string>")
    }

    @Test
    fun `an example without a translation is what the design says 1`() {
        val without: Map<String, String> = generated()
        without.samples().shouldContain("backLabel = \"Back\"")
        generated("string:example.back" to """{"en": "Back"}""").shouldBe(without)
        generated("string:example.back" to """{"en": "Go back", "es": "Volver"}""")
            .shouldBe(without)
    }

    @Test
    fun `words that several strings say in different ways are the ones of their own key 1`() {
        val back: Pair<String, String> = "string:go.back" to """{"en": "Back", "es": "Volver"}"""
        val other: Pair<String, String> = "string:rear" to """{"en": "Back", "es": "Detrás"}"""
        val same: Pair<String, String> = "string:rear" to """{"en": "Back", "es": "Volver"}"""
        generated(back, other).samples().shouldContain("backLabel = \"Back\"")
        generated(back, same).samples().shouldContain("penpotString(Res.string.go_back)")
        val own: Pair<String, String> = "string:back" to """{"en": "Back", "es": "Atrás"}"""
        generated(back, other, own).samples().shouldContain("penpotString(Res.string.back)")
    }

    @Test
    fun `a fixed text without a key has the translation of its words 1`() {
        val back: Pair<String, String> = "string:go.back" to """{"en": "Back", "es": "Volver"}"""
        val generated: Map<String, String> = generated(back, isData = false)
        generated.keys.filter { "values-es" in it }.shouldNotBe(emptyList<String>())
        generated
            .getValue("resources/values-es/strings.xml")
            .shouldContain("<string name=\"back\">Volver</string>")
        generated(isData = false).keys.filter { "values-es" in it }.shouldBeEmpty()
    }
}
