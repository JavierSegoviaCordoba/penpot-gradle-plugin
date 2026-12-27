package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.tasks.PenpotGenerateTask
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import kotlin.test.Test
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** The design that `penpotDownload` leaves, with what Penpot Blueprint says of it. */
internal class PenpotBlueprintTest : GradleProjectTest() {

    /** The files with the short words of the tests, by their ids. */
    private val marked: Map<String, String> =
        mapOf(
            SampleFileId to
                UnderConstructionFiles.library()
                    .replace("\"name\": \"message\"", "\"name\": \"message @string: notice.soon\"")
                    .replace("\"name\": \"title\"", "\"name\": \"title @lines: 2\"")
                    .withTokens(),
            ScreensFileId to UnderConstructionFiles.linked("Screens") { true },
        )

    @Test
    fun `a design is generated from what Blueprint says 1`() {
        val generated: Map<String, String> = generated(BlueprintVersion(marked).files())
        generated.shouldContainKey("resources/values/strings.xml")
        val all: String = generated.values.joinToString("\n")
        listOf("notice_soon", "maxLines = 2,", "TripsScreen(").forEach { all.shouldContain(it) }
    }

    @Test
    fun `a mark with an at sign that is left in a design fails the build 1`() {
        val message: String = shouldThrow<GradleException> { generated(marked) }.message.orEmpty()
        message.shouldContain(
            "of the Penpot file `Library`, and 2 more of its kind: the marks with `@` are not " +
                "read. Say it in Penpot Blueprint with `room`, and take the mark out"
        )
    }

    @Test
    fun `a text that doesn't say what happens when it doesn't fit fails every build 1`() {
        val files: Map<String, String> = BlueprintVersion(marked).files()
        val library: String =
            files
                .getValue(SampleFileId)
                .replace(Regex(""",?"room":"(\\.|[^"\\])*""" + "\""), "")
                .replace("{,", "{")
        shouldThrow<GradleException> { generated(files + (SampleFileId to library)) }
            .message
            .orEmpty()
            .shouldContain("say what happens when")
    }

    @Test
    fun `what goes nowhere, what the app chooses and what shrinks are generated 1`() {
        val library: String =
            marked
                .getValue(SampleFileId)
                .replace("message @string: notice.soon", "message @data @string: notice.soon")
                .replace("@under-construction", "@under-construction\\n@shrink: title = type.body")
        val screens: String =
            marked
                .getValue(ScreensFileId)
                .replace("\"name\": \"back\"", "\"name\": \"back @external: Help center\"")
                .replace("link @navigate: Trips", "link @missing: Refunds")
                .replace("@entry", "@entry: A link of an email")
        val files: Map<String, String> = mapOf(SampleFileId to library, ScreensFileId to screens)
        val all: String = generated(BlueprintVersion(files).files()).values.joinToString("\n")
        listOf("Refunds", "Help center", "smallest = ").forEach { all.shouldContain(it) }
    }

    @Test
    fun `a board that isn't a screen changes nothing 1`() {
        val blueprint: Map<String, String> = BlueprintVersion(marked).files()
        val icons: String =
            """"icons": {"id": "icons", "name": "Icons [wide]", "type": "frame", "shapes": ["note"],
                "x": 0, "y": 0, "width": 900, "height": 900, "pluginData":{"penpotBlueprint":
                {"screen": "{\"of\": \"icons\", \"value\": null}"}}},
                "note": {"id": "note", "name": "note", "type": "rect", "width": 10, "height": 10},"""
        val screens: String =
            blueprint
                .getValue(ScreensFileId)
                .replaceFirst("\"shapes\":[", "\"shapes\":[\"icons\",")
                .replaceFirst("\"objects\":{", "\"objects\":{$icons")
        screens.shouldContain("[\"icons\",\"trips-wide\"")
        generated(blueprint + (ScreensFileId to screens)).shouldBe(generated(blueprint))
        // Without what Blueprint says of it, the same board is one more screen
        val asScreen: String =
            screens.replaceFirst("\"pluginData\":{\"penpotBlueprint\"", "\"x\":{\"x\"")
        asScreen.shouldNotBe(screens)
        generated(blueprint + (ScreensFileId to asScreen)).shouldNotBe(generated(blueprint))
    }

    @Test
    fun `the translations of Blueprint are resources of their languages 1`() {
        val files: Map<String, String> =
            BlueprintVersion(marked)
                .files(
                    data =
                        mapOf(
                            "languages" to """["en", "es", "pt-BR"]""",
                            "string:notice.soon" to
                                """{"en": "This screen will be ready soon.",
                                    "es": "Esta pantalla estará lista pronto.",
                                    "pt-BR": "Esta tela ficará pronta em breve."}""",
                        )
                )
        val generated: Map<String, String> = generated(files)
        generated
            .getValue("resources/values-es/strings.xml")
            .shouldContain(
                "<string name=\"notice_soon\">Esta pantalla estará lista pronto.</string>"
            )
        generated
            .getValue("resources/values-pt-rBR/strings.xml")
            .shouldContain(
                "<string name=\"notice_soon\">Esta tela ficará pronta em breve.</string>"
            )
    }

    @Test
    fun `what the code can't do fails a strict build and is told in the others 1`() {
        val files: Map<String, String> =
            BlueprintVersion(marked)
                .files(more = mapOf("button-label" to mapOf("calendar" to """{"view": "month"}""")))
        generated(files)
        val message: String =
            shouldThrow<GradleException> { generated(files, isStrict = true) }.message.orEmpty()
        message.shouldContain("Penpot Blueprint says what the generator can't do")
        message.shouldContain("`button > label` of the Penpot file `Library`: it is")
    }

    @Test
    fun `the data that can't be read is an error that says the layer and why 1`() {
        val files: Map<String, String> =
            BlueprintVersion(marked)
                .files(more = mapOf("button" to mapOf("click" to """{"kind": "jump"}""")))
        shouldThrow<GradleException> { generated(files) }
            .message
            .orEmpty()
            .shouldContain("`click` of `button` of the Penpot file `Library` can't be read")
    }

    /** The files that `penpotGenerate` writes of the Penpot [files]. */
    private fun generated(
        files: Map<String, String>,
        isStrict: Boolean = false,
    ): Map<String, String> {
        val generated: MutableMap<String, String> = sortedMapOf()
        blueprintProject(files, isStrict) { generate ->
            generate.run()
            listOf(
                    "kotlin" to generate.kotlinDirectory,
                    "resources" to generate.resourcesDirectory,
                    "reports" to generate.reportDirectory,
                )
                .forEach { (name, directory) ->
                    val root: File = directory.get().asFile
                    root.walk().filter(File::isFile).forEach {
                        generated["$name/${it.relativeTo(root).invariantSeparatorsPath}"] =
                            it.readText()
                    }
                }
        }
        return generated
    }

    private fun blueprintProject(
        files: Map<String, String>,
        isStrict: Boolean,
        test: Project.(PenpotGenerateTask) -> Unit,
    ) {
        gradleProjectTest(name = "sample-design") {
            group = "com.example"
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
            pluginManager.apply("org.jetbrains.compose")
            pluginManager.apply("com.javiersc.penpot")
            extensions.getByType<KotlinMultiplatformExtension>().jvm()
            extensions.getByType<PenpotExtension>().apply {
                fileId(SampleFileId)
                packageName("com.example.design")
                name("Sample")
                screens { screens ->
                    screens.files(ScreensFileId)
                    screens.strings {}
                    if (isStrict) screens.strict()
                }
            }
            evaluate()
            val folder = PenpotDesignFolder(projectDir.resolve("build/penpot/design"))
            folder.write(
                files.keys.map { PenpotDesignFolder.Entry(id = it, name = it, file = "$it.json") }
            )
            files.forEach { (id, json) -> folder.jsonFile(id).writeText(json) }
            test(generateTask())
        }
    }

    private fun String.withTokens(): String =
        replaceFirst("\"data\": {", "\"data\": {\"tokensLib\": ${UnderConstructionFiles.tokens},")

    private companion object {
        const val ScreensFileId: String = "11111111-2222-3333-4444-555555555555"
    }
}
