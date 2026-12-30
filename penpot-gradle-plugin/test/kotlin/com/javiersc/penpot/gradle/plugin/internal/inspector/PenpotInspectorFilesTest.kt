package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedFile
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class PenpotInspectorFilesTest {

    private val files = PenpotInspectorFiles("com.example.design")

    @Test
    fun `a build without it only has the call that draws the app`() {
        val stub: PenpotGeneratedFile = files.stub().single()
        stub.fileName.shouldBe("PenpotInspector.kt")
        stub.content.shouldContain("package com.example.design\n")
        stub.content.shouldContain(
            "public fun PenpotInspector(content: @Composable () -> Unit) {\n    content()\n}\n"
        )
    }

    @Test
    fun `the words of a design are written as they are`() {
        val code: String =
            files
                .inspector(
                    config = PenpotInspectorConfig(server = "https://penpot.example.com"),
                    pieces =
                        PenpotInspectorPieces(
                            screens =
                                listOf(
                                    PenpotInspectorPieces.Screen(
                                        function = "PayNowScreen",
                                        name = "Pay \"now\" in \$",
                                        width = "wide",
                                        isOverlay = false,
                                        penpot = "https://penpot.example.com/#/workspace",
                                    )
                                )
                        ),
                )
                .also { files -> files.map { it.fileName }.shouldBeUnique() }
                .joinToString("\n") { it.content }
        code.shouldContain("""name = "Pay \"now\" in \$",""")
        code.shouldContain("val PayNowScreenWide: PenpotInspectedScreen\n")
        code.shouldContain("val repository: String? = null\n")
        code.shouldContain("internal object PenpotInspectedComponents\n")
    }

    @Test
    fun `without a package there is none`() {
        PenpotInspectorFiles("").stub().single().content.shouldNotContain("package")
    }
}
