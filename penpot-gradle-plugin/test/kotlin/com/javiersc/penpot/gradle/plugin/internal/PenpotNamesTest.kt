package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The names of the layers of any design are names of Kotlin. */
internal class PenpotNamesTest {

    @Test
    fun `a parameter can be named after a number or a word of Kotlin 1`() {
        "2026".toParameterName().shouldBe("value2026")
        "24 h".toParameterName().shouldBe("value24H")
        "week 2".toParameterName().shouldBe("week2")
        "when".toParameterName().shouldBe("`when`")
        "in".toParameterName().shouldBe("`in`")
        "slate-700-5".toParameterName().shouldBe("slate700_5")
    }

    @Test
    fun `the texts of a screen named after numbers and words of Kotlin are its parameters 1`() {
        fun tag(name: String): String =
            ScreenFixture.copy(name, "Inputs / tag", ScreenFixture.text("label", "Text of $name"))
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens("Home", tag("2026"), tag("when")),
                ScreenFixture.api(
                    "Inputs / tag",
                    ScreenFixture.parameter(
                        "label",
                        "String",
                        PenpotParameterContent.Text("label"),
                    ),
                ),
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("    value2026Label: String,\n")
            shouldContain("    whenLabel: String,\n")
        }
    }

    @Test
    fun `a parameter of a component that is a word of Kotlin is in backticks 1`() {
        val generated: PenpotGeneratedScreens =
            ScreenFixture.generate(
                ScreenFixture.screens(
                    "Home",
                    ScreenFixture.copy("trip", "Lists / row", ScreenFixture.text("when", "Friday")),
                ),
                ScreenFixture.api(
                    "Lists / row",
                    ScreenFixture.parameter("when", "String", PenpotParameterContent.Text("when")),
                ),
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").shouldContain("`when` = `when`,")
    }
}
