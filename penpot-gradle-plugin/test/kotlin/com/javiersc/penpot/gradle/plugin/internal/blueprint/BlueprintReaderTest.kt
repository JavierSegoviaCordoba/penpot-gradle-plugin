package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.strings
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** What each layer is, with what comes from its component. */
internal class BlueprintReaderTest {

    private val main: BlueprintFiles.Layer =
        BlueprintFiles.board(
            "card",
            "card",
            BlueprintFiles.text(
                "title",
                "title",
                "Trips",
                says = mapOf("text" to """{"kind": "fixed", "key": "trips.title"}"""),
            ),
            says =
                mapOf(
                    "click" to """{"kind": "undecided"}""",
                    "navigation" to "true",
                ),
        )

    private val problems = BlueprintProblems()

    private fun seen(vararg copies: BlueprintFiles.Layer): (String) -> BlueprintSeen {
        val library =
            BlueprintFile(
                "library",
                BlueprintFiles.file(
                    "Library",
                    emptyList(),
                    listOf(BlueprintFiles.Component(main, "Card")),
                ),
            )
        val screens = BlueprintFile("shop", BlueprintFiles.file("Shop", copies.toList()))
        val reader = BlueprintReader(listOf(library, screens), problems)
        return { id -> reader.see(checkNotNull(reader.find(id, screens))) }
    }

    @Test
    fun `a copy has what its component says, and it didn't say it 1`() {
        val see = seen(BlueprintFiles.copy("copy", "card", main))
        see("copy").own.keys.shouldBeEmpty()
        see("copy").find<BlueprintClick>().shouldBe(BlueprintClick.Undecided())
        see("copy-title").own.keys.shouldBeEmpty()
        see("copy-title").find<BlueprintText>().shouldBe(BlueprintText.Fixed("trips.title"))
        see("copy-title").sayers.getValue(BlueprintKey.Text).id.shouldBe("title")
        problems.errors.shouldBeEmpty()
    }

    @Test
    fun `a copy says other things and takes away others 1`() {
        val see =
            seen(
                BlueprintFiles.copy(
                    "copy",
                    "card",
                    main,
                    says =
                        mapOf(
                            "click" to """{"kind": "action", "description": "opens it"}""",
                            "navigation" to "null",
                        ),
                )
            )
        see("copy").own.keys.shouldBe(setOf(BlueprintKey.Click, BlueprintKey.Navigation))
        see("copy").find<BlueprintClick>().shouldBe(BlueprintClick.Action("opens it"))
        see("copy").find<BlueprintNavigation>().shouldBe(null)
        see("copy").inherited.keys.shouldBe(setOf(BlueprintKey.Click, BlueprintKey.Navigation))
    }

    @Test
    fun `a copy of another copy has what both say, the nearest one first 1`() {
        val first =
            BlueprintFiles.copy(
                "first",
                "card",
                main,
                says = mapOf("click" to """{"kind": "link", "url": "https://example.com"}"""),
            )
        val see = seen(first, BlueprintFiles.copy("second", "card", first))
        see("second").own.keys.shouldBeEmpty()
        see("second").find<BlueprintClick>().shouldBe(BlueprintClick.Link("https://example.com"))
        see("second").find<BlueprintNavigation>().shouldBe(BlueprintNavigation)
    }

    @Test
    fun `the data that can't be read is an error with its layer, told once 1`() {
        val wrong: BlueprintFiles.Layer =
            BlueprintFiles.board(
                "card",
                "card",
                BlueprintFiles.text(
                    "title",
                    "title",
                    "Trips",
                    says =
                        mapOf(
                            "room" to """{"lines": 0, "tooLong": "ellipsis"}""",
                            "colour" to "true",
                        ),
                ),
            )
        val library: JsonObject =
            BlueprintFiles.file(
                "Library",
                emptyList(),
                listOf(BlueprintFiles.Component(wrong, "Card")),
            )
        val screens: JsonObject =
            BlueprintFiles.file(
                "Shop",
                listOf(
                    BlueprintFiles.board(
                        "trips",
                        "Trips [wide]",
                        BlueprintFiles.copy("copy", "card", wrong),
                    )
                ),
            )
        shouldThrow<PenpotGenerationException> { design("library" to library, "shop" to screens) }
            .messages
            .shouldContainExactly(
                "Penpot Blueprint: `room` of `card > title` of the Penpot file `Library` can't be " +
                    "read: `value.lines` is 0, and it has to be a whole number from 1",
                "Penpot Blueprint: `colour` of `card > title` of the Penpot file `Library` can't " +
                    "be read: this version of the plugin doesn't know it",
            )
    }

    @Test
    fun `every page of a file keeps its own boards 1`() {
        val file: JsonObject =
            BlueprintFiles.file(
                "Shop",
                listOf(BlueprintFiles.board("home", "Home [wide]")),
                otherPages =
                    listOf(
                        listOf(
                            BlueprintFiles.board(
                                "trips",
                                "Trips",
                                says =
                                    mapOf(
                                        "screen" to
                                            """{"name": "Trips", "size": "wide", "opens": "page"}"""
                                    ),
                            )
                        )
                    ),
            )
        val pages: JsonObject? =
            design("shop" to file).files.getValue("shop").child("data")?.child("pagesIndex")
        pages.boards("page").shouldContainExactly("home")
        pages.boards("page-2").shouldContainExactly("trips")
    }

    private fun JsonObject?.boards(page: String): List<String> =
        this?.child(page)
            ?.child("objects")
            ?.child(PenpotScreensExtractor.RootId)
            ?.strings("shapes")
            .orEmpty()

    @Test
    fun `the languages and the strings of a file that can't be read are errors too 1`() {
        val file: JsonObject =
            BlueprintFiles.file(
                "Shop",
                emptyList(),
                data =
                    mapOf(
                        "languages" to """["en", "English"]""",
                        "string:seats" to """{"en": {"one": "{count} seat"}}""",
                        "revision" to "1",
                        "theme" to "dark",
                    ),
            )
        shouldThrow<PenpotGenerationException> { design("shop" to file) }
            .messages
            .shouldContainExactly(
                "Penpot Blueprint: `languages` of the Penpot file `Shop` can't be read: `1` is " +
                    "`English`, and it has to be a language, as `es` or `pt-BR`",
                "Penpot Blueprint: `string:seats` of the Penpot file `Shop` can't be read: `en` " +
                    "has no `other`",
                "Penpot Blueprint: `theme` of the Penpot file `Shop` can't be read: this version " +
                    "of the plugin doesn't know it",
            )
    }
}
