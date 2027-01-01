package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test

/** A dialog and a menu are never as wide as the window only because nobody said their width. */
internal class PenpotOverlayWidthTest {

    @Test
    fun `a menu with a fixed width without a token is a violation 1`() {
        violations("Orders - Sort (menu)", "wide", """"width": 240, "layoutItemHSizing": "fix",""")
            .shouldContainExactly(
                "the menu has a fixed width, 240, without a sizing token, so it would be as wide as the window: make it hug its content or apply a sizing token to its width: none is 240, and the closest are `size.md` (40) and `breakpoint.wide` (840)"
            )
    }

    @Test
    fun `a dialog with a fixed width without a token is a violation 1`() {
        violations("Share (dialog)", "wide", """"width": 40, "layoutItemHSizing": "fix",""")
            .shouldContainExactly(
                "the dialog has a fixed width, 40, without a sizing token, so it would be as wide as the window: apply a sizing token to its width: `size.md` is 40"
            )
    }

    @Test
    fun `a width that the app keeps is right 1`() {
        val token = """"width": 40, "appliedTokens": { "width": "size.md" },"""
        violations("Share (dialog)", "wide", token).shouldBeEmpty()
        violations("Orders - Sort (menu)", "wide", token).shouldBeEmpty()
        violations("Orders - Sort (menu)", "wide", """"width": 240, "layoutItemHSizing": "auto",""")
            .shouldBeEmpty()
    }

    @Test
    fun `a sheet, and a menu as wide as a phone, fill their window 1`() {
        val phone = """"width": 390, "layoutItemHSizing": "fix","""
        violations("Share (sheet)", "narrow", phone).shouldBeEmpty()
        violations("Orders - Sort (menu)", "narrow", phone).shouldBeEmpty()
    }

    /** What the board [name] of [width] breaks, whose size is [root]. */
    private fun violations(name: String, width: String, root: String): List<String> {
        val board =
            """
            {
              "screen": "$name", "width": "$width",
              "root": {
                "name": "$name [$width]", "type": "frame", "layout": "flex",
                "layoutFlexDir": "column", "layoutItemVSizing": "auto", $root
                "children": [${ScreenFixture.copy("option", Option)}]
              }
            }
            """
        return ScreenFixture.generate(board, ScreenFixture.api(Option)).drawingViolations.map {
            it.message
        }
    }

    private companion object {
        const val Option: String = "Menus / option"
    }
}
