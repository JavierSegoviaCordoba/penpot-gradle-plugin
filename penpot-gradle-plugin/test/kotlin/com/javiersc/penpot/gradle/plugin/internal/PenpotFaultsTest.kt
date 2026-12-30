package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.cli.CliCombination
import com.javiersc.penpot.gradle.plugin.internal.cli.CliFaultPictures
import com.javiersc.penpot.gradle.plugin.internal.cli.CliRepair
import com.javiersc.penpot.gradle.plugin.internal.cli.CliTheme
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The faults of `faults.json`: the ones of `penpot-cli` and the ones of the generator. */
internal class PenpotFaultsTest {

    @Test
    fun `what is written is read again, with each kind of repair 1`() {
        val pictures =
            listOf(
                CliFaultPictures(
                    CliCombination.Chosen(listOf(CliTheme("Mode", "Light"))),
                    "b.png",
                    "a.png",
                ),
                CliFaultPictures(CliCombination.AsSaved, "b-2.png", "a-2.png"),
            )
        val faults: List<PenpotFault> =
            listOf(
                    CliRepair.Sure("Apply `x`", pictures),
                    CliRepair.Proposed("Apply `x`", emptyList()),
                    CliRepair.Choice(
                        listOf(CliRepair.Choice.Option("a:1", "Apply `x`", emptyList())),
                        listOf(CliRepair.Choice.Discarded("a:2", "Apply `y`", "It is locked")),
                    ),
                    CliRepair.Impossible("Apply `x`", "It is locked"),
                    CliRepair.ByHand,
                )
                .map { PenpotFault("a", "Library", "Card", "No token", it, isWarning = true) }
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
