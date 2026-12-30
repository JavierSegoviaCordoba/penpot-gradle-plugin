package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** Which components of a design have a test, and why the rest have none. */
internal class PenpotGeneratedTestsTest {

    private fun tests(tokens: String): PenpotGeneratedTests {
        val components: JsonObject = PenpotComponents.extract(ClickedDesignFixture.library())
        return PenpotGeneratedTests.of(
            design =
                PenpotDesign(
                    tokens = tokens,
                    components = components,
                    screens = null,
                    config = ClickedDesignFixture.Config,
                ),
            components = components,
            screens = null,
            photos = emptyMap(),
            kinds = PenpotTestKinds(components = true, assets = false, screens = false),
            screenScales = emptyMap(),
            drawingGroups = emptySet(),
            scale = 1.0,
            code =
                PenpotTestCode(PenpotTestConfig("com.example.design", "com.example.SampleTheme")),
        )
    }

    @Test
    fun `a component has a picture 1`() {
        val tests: PenpotGeneratedTests = tests(ClickedDesignFixture.Tokens)
        tests.pictures.shouldHaveSize(1)
        tests.missing.shouldBeEmpty()
    }

    @Test
    fun `without the token of the breakpoint nothing is drawn, and the report says why 1`() {
        val tests: PenpotGeneratedTests =
            tests(ClickedDesignFixture.Tokens.replace("\"breakpoint\"", "\"other\""))
        tests.pictures.shouldBeEmpty()
        tests.missing.single().shouldContain("the token `breakpoint.wide` doesn't exist")
    }
}
