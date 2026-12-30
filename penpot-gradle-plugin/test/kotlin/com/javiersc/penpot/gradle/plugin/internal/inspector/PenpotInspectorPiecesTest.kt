package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarSizes
import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentApi
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedComponents
import com.javiersc.penpot.gradle.plugin.internal.parsed
import com.javiersc.penpot.gradle.plugin.internal.says
import io.kotest.matchers.collections.shouldContainExactly
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

class PenpotInspectorPiecesTest {

    @Test
    fun `each size of a calendar goes to the only component that Penpot has`() {
        val month = says(PenpotFact.Calendar(PenpotCalendarView.Month))
        val sizes =
            PenpotCalendarSizes(
                design =
                    parsed(
                        """
                    {"components": {"Dates / month": [
                      {"properties": {"size": "default"}, $month},
                      {"properties": {"size": "phone"}, $month}
                    ]}}
                    """
                    ),
            )
        val components =
            PenpotGeneratedComponents(
                files = emptyList(),
                generated = emptyList(),
                violations = emptyList(),
                warnings = emptyList(),
                apis =
                    mapOf(
                        "Dates / month" to api("Dates / month", "Month"),
                        "Dates / month phone" to api("Dates / month phone", "MonthPhone"),
                    ),
                calendars = sizes.mains,
            )
        PenpotInspectorPieces.of(
                config = PenpotInspectorConfig(server = "https://penpot.example.com"),
                packageName = "com.example.design",
                files = mapOf("library" to PenpotFilePlaces.of("library", library)),
                library = "library",
                screenFiles = emptyList(),
                components = components,
                screens = emptyMap(),
            )
            .components
            .map { it.function to it.penpot.substringAfterLast("=") }
            .shouldContainExactly("Month" to "months", "MonthPhone" to "months")
    }

    private val library: JsonObject =
        parsed(
            """
            {"data": {"components": {"1": {"name": "month", "path": "Dates",
              "variantId": "months", "mainInstanceId": "one", "mainInstancePage": "dates"}}}}
            """
        )

    private fun api(name: String, function: String): PenpotComponentApi =
        PenpotComponentApi(
            penpotName = name,
            function = function,
            typeParameters = emptyList(),
            parameters = emptyList(),
            iconFunction = "icon",
            itemIcons = emptyMap(),
            variants = emptyMap(),
        )
}
