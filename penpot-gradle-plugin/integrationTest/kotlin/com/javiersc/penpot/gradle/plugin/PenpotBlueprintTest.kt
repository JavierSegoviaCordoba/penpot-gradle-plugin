package com.javiersc.penpot.gradle.plugin

import com.javiersc.gradle.project.test.extensions.GradleProjectTest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import org.gradle.api.GradleException

/** The design that `penpotDownload` leaves, with what Penpot Blueprint says of it. */
internal class PenpotBlueprintTest : GradleProjectTest() {

    private val design: BlueprintVersion =
        BlueprintVersion(
            mapOf(
                SampleFileId to UnderConstructionFiles.library().withTokens(),
                ScreensFileId to UnderConstructionFiles.linked("Screens"),
            )
        )

    /** The parts that all the layers with this [name] say. */
    private fun BlueprintVersion.saying(
        name: String,
        vararg says: Pair<String, String>,
    ): Map<String, Map<String, String>> = ids(name).associateWith { says.toMap() }

    /** What the notice says of its texts in these tests. */
    private val notice: Map<String, Map<String, String>> =
        design.saying("message", "text" to """{"kind": "fixed", "key": "notice.soon"}""") +
            design.saying("title", "room" to """{"lines": 2, "tooLong": "ellipsis"}""")

    private fun files(
        data: Map<String, String> = emptyMap(),
        more: Map<String, Map<String, String>> = emptyMap(),
    ): Map<String, String> = design.files(data, notice + more)

    @Test
    fun `a design is generated from what Blueprint says 1`() {
        val generated: Map<String, String> = blueprintGeneration(files())
        generated.shouldContainKey("resources/values/strings.xml")
        val all: String = generated.values.joinToString("\n")
        listOf("notice_soon", "maxLines = 2,", "TripsScreen(").forEach { all.shouldContain(it) }
    }

    @Test
    fun `a text that doesn't say what happens when it doesn't fit fails every build 1`() {
        val files: Map<String, String> = files()
        val library: String =
            files
                .getValue(SampleFileId)
                .replace(Regex(""",?"room":"(\\.|[^"\\])*""" + "\""), "")
                .replace("{,", "{")
        shouldThrow<GradleException> { blueprintGeneration(files + (SampleFileId to library)) }
            .message
            .orEmpty()
            .shouldContain("say what happens when")
    }

    @Test
    fun `what goes nowhere, what the app chooses and what shrinks are generated 1`() {
        val screens: String =
            UnderConstructionFiles.linked(
                "Screens",
                screen = {
                    UnderConstructionFiles.screenOf(it).copy(opener = "A link of an email")
                },
            )
        val version =
            BlueprintVersion(
                mapOf(
                    SampleFileId to UnderConstructionFiles.library().withTokens(),
                    ScreensFileId to screens,
                )
            )
        val chosen = """{"kind": "fixed", "key": "notice.soon", "chosen": true}"""
        val shrinks = """{"lines": 1, "tooLong": "shrink", "smallest": "type.body"}"""
        val files: Map<String, String> =
            version.files(
                more =
                    version.saying("message", "text" to chosen) +
                        version.saying("title", "room" to shrinks) +
                        version.saying(
                            "back",
                            "click" to """{"kind": "outside", "name": "Help center"}""",
                        ) +
                        version.saying(
                            "link",
                            "click" to """{"kind": "missing", "name": "Refunds"}""",
                        )
            )
        val all: String = blueprintGeneration(files).values.joinToString("\n")
        listOf("Refunds", "Help center", "smallest = ").forEach { all.shouldContain(it) }
    }

    @Test
    fun `a board that isn't a screen changes nothing 1`() {
        val blueprint: Map<String, String> = files()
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
        blueprintGeneration(blueprint + (ScreensFileId to screens))
            .shouldBe(blueprintGeneration(blueprint))
        // Without what Blueprint says of it, the same board is one more screen
        val asScreen: String =
            screens.replaceFirst("\"pluginData\":{\"penpotBlueprint\"", "\"x\":{\"x\"")
        asScreen.shouldNotBe(screens)
        blueprintGeneration(blueprint + (ScreensFileId to asScreen))
            .shouldNotBe(blueprintGeneration(blueprint))
    }

    @Test
    fun `the translations of Blueprint are resources of their languages 1`() {
        val files: Map<String, String> =
            files(
                data =
                    mapOf(
                        "languages" to """["en", "es", "pt-BR"]""",
                        "string:notice.soon" to
                            """{"en": "This screen will be ready soon.",
                                    "es": "Esta pantalla estará lista pronto.",
                                    "pt-BR": "Esta tela ficará pronta em breve."}""",
                    )
            )
        val generated: Map<String, String> = blueprintGeneration(files)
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
            files(more = mapOf("button-label" to mapOf("calendar" to """{"view": "month"}""")))
        blueprintGeneration(files)
        val message: String =
            shouldThrow<GradleException> { blueprintGeneration(files, isStrict = true) }
                .message
                .orEmpty()
        message.shouldContain("Penpot Blueprint says what the generator can't do")
        message.shouldContain("`button > label` of the Penpot file `Library`: it is")
    }

    @Test
    fun `the data that can't be read is an error that says the layer and why 1`() {
        val files: Map<String, String> =
            files(more = mapOf("button" to mapOf("click" to """{"kind": "jump"}""")))
        shouldThrow<GradleException> { blueprintGeneration(files) }
            .message
            .orEmpty()
            .shouldContain("`click` of `button` of the Penpot file `Library` can't be read")
    }
}
