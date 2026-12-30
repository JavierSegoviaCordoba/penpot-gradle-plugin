package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The keys that a person writes are resources of Compose. */
internal class PenpotStringKeyTest {

    @Test
    fun `a key can start with a number, and its name in the code can't 1`() {
        PenpotStringRules.isKey("404.title").shouldBe(true)
        PenpotStringKeys.normalized("404.title").shouldBe("text_404_title")
        PenpotStringRules.isKey("payments.record").shouldBe(true)
        PenpotStringRules.isKey("Payments").shouldBe(false)
        PenpotStringRules.isKey("payments..record").shouldBe(false)
    }
}
