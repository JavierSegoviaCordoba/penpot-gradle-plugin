package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test

internal class PenpotProjectNamesTest {

    @Test
    fun `project names in pascal case 1`() {
        "design".pascalCase().shouldBe("Design")
        "sample-design".pascalCase().shouldBe("SampleDesign")
        "sample_design system".pascalCase().shouldBe("SampleDesignSystem")
        "sampleDesign".pascalCase().shouldBe("SampleDesign")
        "HTTPClient".pascalCase().shouldBe("HttpClient")
        "design2".pascalCase().shouldBe("Design2")
    }
}
