package com.javiersc.penpot.gradle.plugin.internal

/**
 * The stories of a gallery of the design, as Storytale reads them: one for each component, drawing
 * and kind of token, where you choose which of its states is drawn. The samples are the ones of the
 * tests, with the data that the design has.
 */
internal object PenpotStories {

    /** The files of the stories of the [tests], by their path from the root of the sources. */
    fun files(tests: PenpotGeneratedTests, packageName: String, theme: String): Map<String, String> {
        val samples: Map<String, String> =
            tests.files.filterKeys { it.substringAfterLast("/") !in TestOnly }
        val stories: Map<String, String> =
            tests.pictures
                .filter { it.theme.name == null }
                .groupBy { it.test }
                .map { (test, states) -> story(test, states, packageName, theme) }
                .toMap()
        return samples + stories
    }

    private fun story(
        test: String,
        states: List<PenpotTestPicture>,
        packageName: String,
        theme: String,
    ): Pair<String, String> {
        val samplesPackage: String = test.substringBeforeLast(".")
        val kind: String = samplesPackage.substringAfterLast(".")
        val name: String = test.substringAfterLast(".").removeSuffix("Test")
        val labels: String = states.joinToString { quoted(it.label) }
        val branches: String =
            states.joinToString("\n") {
                "            ${quoted(it.label)} -> \"${it.sample}\""
            }
        val directory = "${packageName.replace(".", "/")}/stories/$kind"
        return "$directory/$name.story.kt" to
            """
            |// Generated from the Penpot design. Do not edit it.
            |
            |package $packageName.stories.$kind
            |
            |import $theme
            |import $samplesPackage.penpotScreenSamples
            |import androidx.compose.foundation.layout.size
            |import androidx.compose.ui.Modifier
            |import androidx.compose.ui.unit.dp
            |import org.jetbrains.compose.storytale.story
            |
            |internal val $name by story {
            |    val state by parameter(listOf($labels))
            |    val sample: String =
            |        when (state) {
            |$branches
            |            else -> error("Unknown state: " + state)
            |        }
            |    ${theme.substringAfterLast(".")} {
            |        val drawn = penpotScreenSamples.getValue(sample)
            |        val board = drawn.boards.values.first()
            |        drawn.content(Modifier.size(board.width.dp, board.height.dp))
            |    }
            |}
            |"""
                .trimMargin()
    }

    private fun quoted(text: String): String =
        "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""

    /** What the tests write to compare pictures, which a gallery doesn't have. */
    private val TestOnly: Set<String> = setOf("PenpotTestCases.kt", "PenpotTesting.kt")
}
