package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The faults of `faults.json`: the ones of `penpot-cli` and the ones of the generator. */
internal class PenpotFaultsTest {

    @Test
    fun `a fault is read with what it asks and why it has no fix 1`() {
        val faults: List<PenpotFault> =
            PenpotFault.read(
                """
                [
                  { "id": "button-color", "file": "Library", "layer": "Button > label",
                    "problem": "No token", "fix": "Apply `color.ink`", "ask": true },
                  { "id": "icon-size", "file": "Library", "layer": "Icon", "problem": "Two sizes",
                    "fix": null, "why": "Two tokens have this size", "warning": true }
                ]
                """
            )
        faults[0].run {
            asks.shouldBe(true)
            hasFix.shouldBe(true)
            isWarning.shouldBe(false)
        }
        faults[1].run {
            asks.shouldBe(false)
            hasFix.shouldBe(false)
            why.shouldBe("Two tokens have this size")
            isWarning.shouldBe(true)
        }
    }

    @Test
    fun `the pictures are one for each theme or only one 1`() {
        val faults: List<PenpotFault> =
            PenpotFault.read(
                """
                [{ "id": "a", "before": { "Mode/Light": "b-l.png", "Mode/Dark": "b-d.png" },
                   "after": "a.png" },
                 { "id": "b", "before": null }]
                """
            )
        faults[0].before.shouldBe(mapOf("Mode/Light" to "b-l.png", "Mode/Dark" to "b-d.png"))
        faults[0].after.shouldBe(mapOf("" to "a.png"))
        faults[1].before.shouldBe(emptyMap())
    }

    @Test
    fun `what is written is read again 1`() {
        val faults =
            listOf(
                PenpotFault(
                    id = "a",
                    file = "Library",
                    layer = "Card",
                    problem = "No token",
                    fix = "Apply `x`",
                    asks = true,
                    before = mapOf("Mode/Light" to "b.png"),
                )
            )
        PenpotFault.read(PenpotFault.write(faults)).shouldBe(faults)
    }

    @Test
    fun `a name that is used again takes a number 1`() {
        PenpotFault.named(listOf("a", "a", "b", "a").map { PenpotFault(it, "", "", "") })
            .map { it.id }
            .shouldContainExactly("a", "a-2", "b", "a-3")
    }

    @Test
    fun `a name is in lower case with hyphens and without accents 1`() {
        PenpotFault.id("Botón / Primary", "label", "Tokens").shouldBe("boton-primary-label-tokens")
    }

    @Test
    fun `a translation that would be drawn wrong always fails, the others only with strict 1`() {
        val english =
            mapOf(
                "save" to PenpotStringValue(mapOf("" to "Save")),
                "cancel" to PenpotStringValue(mapOf("" to "Cancel")),
            )
        val translation =
            mapOf(
                "save" to PenpotStringValue(mapOf("" to "Guardar %1\$s")),
                "old" to PenpotStringValue(mapOf("" to "Viejo")),
            )
        val check = PenpotTranslationCheck.of("es", translation, english)
        fun List<PenpotFault>.summary() = map { it.id to it.isWarning }
        check
            .asFaults(strict = false)
            .summary()
            .shouldContainExactly(
                "translation-es-save" to false,
                "translation-es-cancel" to true,
                "translation-es-old" to true,
            )
        check.asFaults(strict = true).map { it.isWarning }.shouldContainExactly(false, false, false)
        PenpotTranslationCheck.of("es", english, english).asFaults(strict = true).shouldBeEmpty()
    }
}
