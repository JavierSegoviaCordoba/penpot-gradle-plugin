package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** A copy in a slot of another one that hugs its layers is as wide as them, as out of a slot. */
internal class PenpotSlotHugsTest {

    @Test
    fun `a copy in a slot that hugs the layer that fills its main has its own width 1`() {
        code(copy = "auto").shouldContain("modifier = Modifier.width(IntrinsicSize.Max),")
    }

    @Test
    fun `a copy in a slot that fills it takes its width 1`() {
        code(copy = "fill").shouldNotContain("IntrinsicSize")
    }

    /** A screen with a form, in whose slot there is a choice with the sizing [copy]. */
    private fun code(copy: String): String {
        val choice: String =
            ScreenFixture.copy("choice", Choice).replaceFirst("\"auto\"", "\"$copy\"")
        val (name: String, api: PenpotComponentApi) = ScreenFixture.api(Choice)
        val slot: PenpotComponentParameter =
            ScreenFixture.parameter(
                name = "choice",
                type = "@Composable () -> Unit",
                content = PenpotParameterContent.Slot("choice", emptyList()),
                kind = PenpotComponentParameter.Kind.Slot,
            )
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens("Home", ScreenFixture.copy("form", Form, choice)),
                name to api.copy(fillsWidth = true),
                ScreenFixture.api(Form, slot),
            )
        generated.drawingViolations.shouldBeEmpty()
        return generated.files.getValue("HomeScreen.kt")
    }

    private companion object {
        const val Choice: String = "Inputs / choice"
        const val Form: String = "Forms / form"
    }
}
