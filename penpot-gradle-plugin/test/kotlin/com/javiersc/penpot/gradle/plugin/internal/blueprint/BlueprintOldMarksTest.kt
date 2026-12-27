package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Change
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Component
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Layer
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.board
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.copy
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.file
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.text
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** The marks with `@` of before Blueprint, which are never read nor left out in silence. */
internal class BlueprintOldMarksTest {

    private fun library(vararg components: Component): Pair<String, JsonObject> =
        "library" to file("Library", emptyList(), components.toList())

    private fun main(vararg layers: Layer, says: Map<String, String> = emptyMap()): Layer =
        board("main", "main", *layers, says = says)

    private fun errorOf(
        vararg files: Pair<String, JsonObject>,
        customMarks: Set<String> = emptySet(),
    ): String =
        shouldThrow<PenpotGenerationException> { design(*files, customMarks = customMarks) }
            .message
            .orEmpty()

    @Test
    fun `a mark in the name of a layer fails with the part that takes its place 1`() {
        errorOf(
                library(
                    Component(
                        main(
                            text("title", "title @LINES: 2", "Trips"),
                            text("detail", "detail @lines: 1", "Today"),
                        ),
                        "Card",
                    )
                )
            )
            .shouldContain(
                "`@lines: 1` is in the name of `main > detail @lines: 1` of the Penpot file " +
                    "`Library`, and 1 more of its kind: the marks with `@` are not read. Say it " +
                    "in Penpot Blueprint with `room`, and take the mark out"
            )
    }

    @Test
    fun `a mark in an annotation fails, also if Blueprint says the same 1`() {
        val button =
            Component(
                main(says = mapOf("click" to """{"kind": "undecided"}""")),
                "Button",
                annotation = "Saves the form.\n@clickable: button",
            )
        errorOf(library(button)).shouldContain("`@clickable: button` is in the annotation of")
    }

    @Test
    fun `a mark of what a project draws by hand or of a bar fails 1`() {
        fun error(mark: String): String =
            errorOf(
                library(Component(main(), "Map", annotation = mark)),
                customMarks = setOf("route-map", "status-bar"),
            )
        error("@route-map").shouldContain("with `custom`")
        error("@status-bar").shouldContain("with `systemBar`")
    }

    @Test
    fun `a mark of a component is told once, and not in its copies 1`() {
        val card: Layer = main(text("title", "title @data", "Trips"))
        val screen: Layer = board("home", "Home [wide]", copy("card", "card", card))
        errorOf(library(Component(card, "Card")), "shop" to file("Shop", listOf(screen))).run {
            shouldContain("`@data` is in the name of `main > title @data`")
            shouldNotContain("more of its kind")
        }
    }

    @Test
    fun `an at sign that is no mark is only part of a name or a text 1`() {
        val card: Layer =
            main(
                text("mail", "jane@example.com", "jane@example.com"),
                // Penpot names a text after what it says
                text("words", "Write to @data", "Write to @data"),
                board("team", "team @home"),
            )
        val design: BlueprintDesign =
            design(
                library(Component(card, "Card", annotation = "For the @team, and\n@home too")),
                "shop" to
                    file(
                        "Shop",
                        listOf(
                            board(
                                "home",
                                "Home [wide]",
                                copy(
                                    "card",
                                    "card",
                                    card,
                                    changes = mapOf("words" to Change(words = "Hello @text")),
                                ),
                            )
                        ),
                    ),
            )
        design.name("mail").shouldBe("jane@example.com")
        design.name("team").shouldBe("team home")
        design.annotation("main").shouldBe("For the team, and\nhome too")
    }
}
