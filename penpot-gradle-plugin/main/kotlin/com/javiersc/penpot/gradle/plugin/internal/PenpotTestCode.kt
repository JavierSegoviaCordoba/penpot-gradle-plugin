package com.javiersc.penpot.gradle.plugin.internal

/** How the tests of a design draw. */
internal data class PenpotTestConfig(
    /** The package of the design, as `com.example.design`. */
    val packageName: String,
    /** The composable that gives the theme with its fonts, as `com.example.design.TestTheme`. */
    val theme: String,
    /** The themes that they draw in, the default one first. */
    val themes: List<PenpotTestTheme> = listOf(PenpotTestTheme()),
    /** The name of the generated theme, as `Sample`. */
    val themeName: String = "",
)

/**
 * The program that draws the design with Compose for web: the samples of each kind in their package,
 * and what draws the ones that it is asked for. What it draws isn't in the code, so another list of
 * pictures doesn't compile it again.
 */
internal class PenpotTestCode(private val config: PenpotTestConfig) {

    /** The name of the test of [what] of [kind], as `com.example.testing.assets.IconsIconTest`. */
    fun testOf(kind: String, what: String): String =
        "${packageOf(kind)}.${what.toPascalName()}Test"

    /** The package of the tests of [kind], as `com.example.design.testing.components`. */
    fun packageOf(kind: String): String = "$Root.$kind"

    private val Root: String = "${config.packageName}.$Directory"

    /**
     * The samples of [kind] in their own package, so they aren't mixed with the ones of the
     * screens. They read the components and the theme of the design by their names.
     */
    fun samples(files: Map<String, String>, kind: String): Map<String, String> =
        files.mapValues { (_, code) ->
            val old = "package ${config.packageName}\n"
            if (old !in code) penpotFail("A sample isn't in the package `${config.packageName}`")
            code.replaceFirst(old, "package ${packageOf(kind)}\n\nimport ${config.packageName}.*\n")
        }

    /** How the samples of [kind] are drawn, each one with the margin of its picture. */
    fun cases(kind: String): Pair<String, String> {
        val hasMargin: Boolean = kind != Screens
        val margin: String = if (hasMargin) " + (2 * $Margin * board.scale).toInt()" else ""
        val modifier: String = if (hasMargin) "Modifier.padding($Margin.dp)" else "Modifier"
        val imports: List<String> =
            listOf(
                    "$Root.PenpotTestCase",
                    "${config.packageName}.*",
                    "androidx.compose.foundation.layout.Box",
                    "androidx.compose.foundation.layout.padding".takeIf { hasMargin },
                    "androidx.compose.ui.Modifier",
                    "androidx.compose.ui.unit.dp".takeIf { hasMargin },
                )
                .filterNotNull()
                .sorted()
        return "PenpotTestCases.kt" to
            """
            |// Generated from the Penpot design. Do not edit it.
            |
            |package ${packageOf(kind)}
            |
            |${imports.joinToString("\n") { "import $it" }}
            |
            |/** The board [width] of the [sample], as its picture of Penpot has it. */
            |internal fun penpotTestCase(sample: String, width: String): PenpotTestCase {
            |    val drawn: PenpotScreenSample = penpotScreenSamples.getValue(sample)
            |    val board: PenpotScreenBoard = drawn.boards.getValue(width)
            |    return PenpotTestCase(
            |        width = board.width$margin,
            |        height = board.height$margin,
            |        focusedField = board.focusedField,
            |        drawsCursor = board.drawsCursor,
            |    ) {
            |        PenpotScreenReference(board) { Box($modifier) { drawn.content(it) } }
            |    }
            |}
            |"""
                .trimMargin()
    }

    /** The program, which draws the samples of the [kinds]. */
    fun support(kinds: Collection<String>): Pair<String, String> {
        val theme: String = config.theme.substringAfterLast(".")
        val branches: String =
            kinds.sorted().joinToString("\n") {
                "            \"$it\" -> ${it}Case(sample, width)"
            }
        // With other names, as a package can have the name of a parameter
        val cases: String =
            kinds.sorted().joinToString("\n") {
                "import ${packageOf(it)}.penpotTestCase as ${it}Case"
            }
        return "PenpotTesting.kt" to
            """
            |// Generated from the Penpot design. Do not edit it.
            |
            |@file:OptIn(
            |    ExperimentalResourceApi::class,
            |    ExperimentalTestApi::class,
            |    ExperimentalWasmJsInterop::class,
            |    InternalTestApi::class,
            |)
            |
            |package $Root
            |
            |import ${config.theme}
            |import androidx.compose.runtime.Composable
            |import androidx.compose.runtime.CompositionLocalProvider
            |import androidx.compose.ui.geometry.Size
            |import androidx.compose.ui.graphics.asSkiaBitmap
            |import androidx.compose.ui.test.ExperimentalTestApi
            |import androidx.compose.ui.test.InternalTestApi
            |import androidx.compose.ui.test.captureToImage
            |import androidx.compose.ui.test.hasSetTextAction
            |import androidx.compose.ui.test.onRoot
            |import androidx.compose.ui.test.performTextInputSelection
            |import androidx.compose.ui.test.requestFocus
            |import androidx.compose.ui.test.v2.runSkikoComposeUiTest
            |import androidx.compose.ui.text.TextRange
            |import kotlin.js.Promise
            |import kotlinx.coroutines.CoroutineScope
            |import kotlinx.coroutines.Dispatchers
            |import kotlinx.coroutines.await
            |import kotlinx.coroutines.launch
            |import org.jetbrains.compose.resources.ExperimentalResourceApi
            |import org.jetbrains.compose.resources.LocalResourceReader
            |import org.jetbrains.compose.resources.ResourceReader
            |import org.jetbrains.compose.resources.awaitPendingResourceStateLoads
            |$cases
            |
            |/** A sample in a window of [width] × [height] pixels. */
            |internal class PenpotTestCase(
            |    val width: Int,
            |    val height: Int,
            |    /** The text field with the focus, from 0, null if none has it. */
            |    val focusedField: Int?,
            |    /** If the design draws the cursor of that field. */
            |    val drawsCursor: Boolean,
            |    val content: @Composable () -> Unit,
            |) {
            |    companion object {
            |        fun of(kind: String, sample: String, width: String): PenpotTestCase = when (kind) {
            |$branches
            |            else -> error("There are no samples of `${'$'}kind`")
            |        }
            |    }
            |}
            |
            |@JsFun("() => penpotTests.cases()") private external fun penpotTestsCases(): String
            |
            |@JsFun("name => penpotTests.open(name)") private external fun penpotTestsOpen(name: String): Int
            |
            |@JsFun("index => penpotTests.byte(index)") private external fun penpotTestsByte(index: Int): Int
            |
            |@JsFun("() => penpotTests.pause()") private external fun penpotTestsPause(): Promise<JsAny?>
            |
            |@JsFun("(name, address, width, height) => penpotTests.painted(name, address, width, height)")
            |private external fun penpotTestsPainted(name: String, address: Int, width: Int, height: Int)
            |
            |@JsFun("(name, error) => penpotTests.failed(name, error)")
            |private external fun penpotTestsFailed(name: String, error: String)
            |
            |@JsFun("() => penpotTests.done()") private external fun penpotTestsDone()
            |
            |/** The resources of the project, from the disk. */
            |private object PenpotTestResources : ResourceReader {
            |
            |    private val files: MutableMap<String, ByteArray> = mutableMapOf()
            |
            |    override suspend fun read(path: String): ByteArray = files.getOrPut(path) {
            |        ByteArray(penpotTestsOpen(path)) { penpotTestsByte(it).toByte() }
            |    }
            |
            |    override suspend fun readPart(path: String, offset: Long, size: Long): ByteArray =
            |        read(path).copyOfRange(offset.toInt(), (offset + size).toInt())
            |
            |    override fun getUri(path: String): String = path
            |}
            |
            |/** Draws the [case] in the [theme], and gives its pixels as the picture [name]. */
            |private fun penpotTest(name: String, theme: String, case: PenpotTestCase): Promise<JsAny?> =
            |    runSkikoComposeUiTest(size = Size(case.width.toFloat(), case.height.toFloat())) {
            |        setContent {
            |            CompositionLocalProvider(LocalResourceReader provides PenpotTestResources) {
            |                PenpotTestTheme(theme, case.content)
            |            }
            |        }
            |        // The resources load on their own, and the picture waits for them
            |        waitForIdle()
            |        awaitPendingResourceStateLoads()
            |        waitForIdle()
            |        case.focusedField?.let {
            |            val field = onAllNodes(hasSetTextAction())[it]
            |            field.requestFocus()
            |            waitForIdle()
            |            // The design doesn't draw the text that a field selects with the focus
            |            field.performTextInputSelection(TextRange.Zero)
            |            waitForIdle()
            |            // Its cursor is hidden half of each second
            |            if (!case.drawsCursor) {
            |                mainClock.autoAdvance = false
            |                mainClock.advanceTimeBy(750)
            |            }
            |        }
            |        waitForIdle()
            |        val bitmap = onRoot().captureToImage().asSkiaBitmap()
            |        val pixels = checkNotNull(bitmap.peekPixels()) { "The picture has no pixels" }
            |        penpotTestsPainted(name, pixels.addr, bitmap.width, bitmap.height)
            |        pixels.close()
            |        bitmap.close()
            |    }.unsafeCast()
            |
            |/** Draws the cases that `penpotTest` asks for, one after another. */
            |fun main() {
            |    CoroutineScope(Dispatchers.Default).launch {
            |        for (line in penpotTestsCases().lines()) {
            |            val (kind, sample, width, theme, name) = line.split("\t")
            |            penpotTestsPause().await<JsAny?>()
            |            try {
            |                penpotTest(name, theme, PenpotTestCase.of(kind, sample, width)).await<JsAny?>()
            |            } catch (error: Throwable) {
            |                penpotTestsFailed(name, error.stackTraceToString())
            |            }
            |        }
            |        penpotTestsDone()
            |    }
            |}
            |
            |"""
                .trimMargin() + themes(theme)
    }

    /** The composable of the themes that are compared: [theme] has a parameter for each group. */
    private fun themes(theme: String): String = buildString {
        append("/** The theme of the design, or the one that [name] says. */\n")
        append("@Composable\n")
        append("private fun PenpotTestTheme(name: String, content: @Composable () -> Unit) {\n")
        append("    when (name) {\n")
        config.themes.forEach { other ->
            val (group: PenpotThemeGroup, value: PenpotTheme) = other.change ?: return@forEach
            val enum = "${config.packageName}.${group.enumName(config.themeName)}"
            append("        \"${other.name}\" -> ")
            append("$theme(${group.parameter} = $enum.${value.entryName}) { content() }\n")
        }
        append("        else -> $theme { content() }\n    }\n}\n")
    }

    companion object {
        /** The last part of the package of the generated tests. */
        const val Directory: String = "testing"

        const val Tokens: String = "tokens"
        const val Components: String = "components"
        const val Assets: String = "assets"
        const val Screens: String = "screens"

        /** What the shadows of a design need around a component, in units of the design. */
        const val Margin: Int = 48
    }
}
