package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonElement

/** The pages that the plugin writes, which have the same style. */
internal object PenpotReportPage {

    /** The page [template] of the resources with [data] in the place of its [key]. */
    fun of(template: String, key: String, data: JsonElement): String =
        resource(template)
            .replace(StyleKey, resource(Style))
            // A text of the design can't close the script where the data is
            .replace(key, data.toString().replace("<", "\\u003c"))

    private fun resource(name: String): String =
        checkNotNull(PenpotReportPage::class.java.getResource(name)) {
                "`$name` isn't in the plugin"
            }
            .readText()

    private const val Style: String = "report.css"

    private const val StyleKey: String = "PENPOT_REPORT_STYLE"
}
