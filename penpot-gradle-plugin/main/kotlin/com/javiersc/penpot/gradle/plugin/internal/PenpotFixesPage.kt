package com.javiersc.penpot.gradle.plugin.internal

import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The page with the faults of the design: the ones that `penpotApply` fixes, with a picture before
 * and after, the ones whose fix a person has to confirm, and the ones to fix by hand in Penpot.
 */
internal object PenpotFixesPage {

    /** The scale of the pictures of `penpot-cli fixes`. */
    private const val Scale: Int = 2

    /**
     * Writes the page of the [faults], whose pictures are paths from [directory]. The page
     * completes [command] with the fixes that a person selects.
     */
    fun write(faults: List<PenpotFault>, directory: File, command: String): File {
        val data =
            JsonObject(
                mapOf(
                    "command" to JsonPrimitive(command),
                    "scale" to JsonPrimitive(Scale),
                    "faults" to JsonArray(faults.map(PenpotFault::json)),
                )
            )
        val page: File = directory.resolve("index.html")
        page.writeText(PenpotReportPage.of("fixes-report.html", "PENPOT_FIXES_DATA", data))
        return page
    }
}
