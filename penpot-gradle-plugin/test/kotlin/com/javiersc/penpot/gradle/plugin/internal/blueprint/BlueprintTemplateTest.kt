package com.javiersc.penpot.gradle.plugin.internal.blueprint

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test

internal class BlueprintTemplateTest {

    private val total = BlueprintPiece("total", "3", isData = true, skips = 1)

    @Test
    fun `a piece can be the second one of the same words 1`() {
        BlueprintTemplate("3 of 3 seats", listOf(total)).form.shouldBe("3 of {total} seats")
        val done = BlueprintPiece("done", "3", isData = true)
        val both = BlueprintTemplate("3 of 3 seats", listOf(done, total.copy(skips = 0)))
        both.form.shouldBe("{done} of {total} seats")
        both.lost.shouldBeEmpty()
    }

    @Test
    fun `a piece that skips more words than there are is lost 1`() {
        val template = BlueprintTemplate("3 seats", listOf(total))
        template.lost.shouldContainExactly(total)
        template.form.shouldBe("3 seats")
    }
}
