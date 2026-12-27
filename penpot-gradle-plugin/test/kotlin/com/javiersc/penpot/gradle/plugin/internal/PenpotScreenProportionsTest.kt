package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The proportion lock of a board that fills one axis: the other one follows it. */
internal class PenpotScreenProportionsTest {

    private val cover: Pair<String, PenpotComponentApi> = ScreenFixture.api("Cards / cover")

    /** A cover of 800 by 320, whose component is 400 by 180, with [sizes]. */
    private fun home(sizes: String): PenpotGeneratedScreens =
        ScreenFixture.generate(
            ScreenFixture.screens(
                "Home",
                """
                {
                  "name": "cover", "type": "frame", "width": 800, "height": 320, $sizes,
                  "copy": { "component": "Cards / cover", "group": "Cards", "mainWidth": 400, "mainHeight": 180 },
                  "children": []
                }
                """,
            ),
            cover,
        )

    private fun PenpotGeneratedScreens.home(): String = files.getValue("HomeScreen.kt")

    @Test
    fun `the height of a copy that fills its column follows its width 1`() {
        val generated: PenpotGeneratedScreens =
            home(
                """"layoutItemHSizing": "fill", "layoutItemVSizing": "fix", "proportionLock": true"""
            )
        generated.drawingViolations.shouldBeEmpty()
        with(generated.home()) {
            shouldContain(Regex("""\.fillMaxWidth\(\)\s+\.aspectRatio\(800f / 320f\)"""))
            shouldContain("import androidx.compose.foundation.layout.aspectRatio")
        }
    }

    @Test
    fun `the width of a copy that fills the height follows it 1`() {
        home(""""layoutItemHSizing": "fix", "layoutItemVSizing": "fill", "proportionLock": true""")
            .home()
            .shouldContain("aspectRatio(800f / 320f, matchHeightConstraintsFirst = true)")
    }

    @Test
    fun `a height with a token keeps it 1`() {
        with(
            home(
                    """
                    "layoutItemHSizing": "fill", "layoutItemVSizing": "fix", "proportionLock": true,
                    "appliedTokens": { "height": "size.md" }
                    """
                )
                .home()
        ) {
            shouldContain(".height(SampleTheme.size.md)")
            shouldNotContain("aspectRatio")
        }
    }

    @Test
    fun `without the lock a height of its own is a violation 1`() {
        home(""""layoutItemHSizing": "fill", "layoutItemVSizing": "fix"""")
            .drawingViolations
            .map { it.message.substringBefore(": use") }
            .distinct()
            .shouldContainExactly("`cover`: height 320 is fixed: `Cards / cover` is 180")
    }
}
