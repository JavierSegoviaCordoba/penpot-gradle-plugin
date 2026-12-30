package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** The form of what the screens file has, and which of its values are once in memory. */
internal class PenpotSortedValuesTest {

    private val text: String =
        """{"type": "text", "name": "title", "appliedTokens": {"fill": "color.text"}}"""

    private val board: JsonObject =
        PenpotSortedValues()
            .layer(
                parsed("""{"width": 10.004, "root": {"children": [$text, $text], "a": 1.239}}""")
            )

    @Test
    fun `the keys are sorted and the numbers have two decimals 1`() {
        board
            .toString()
            .shouldBe(
                """{"root":{"a":1.24,"children":[$Sorted,$Sorted]},"width":10}""",
            )
    }

    @Test
    fun `equal layers are two and their equal values are one 1`() {
        val (one: JsonObject, other: JsonObject) = board.child("root")!!.objects("children")
        one.shouldBe(other)
        one.shouldNotBeSameInstanceAs(other)
        one.child("appliedTokens").shouldBeSameInstanceAs(other.child("appliedTokens"))
    }

    private companion object {
        const val Sorted: String =
            """{"appliedTokens":{"fill":"color.text"},"name":"title","type":"text"}"""
    }
}
