package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** Each board is in the Penpot file of its width. */
internal object BoardFileWidthRule : PenpotRule<List<JsonObject>, PenpotScreenViolation> {

    override val id: String = "board-file-width"

    override fun check(subject: List<JsonObject>): List<PenpotScreenViolation> =
        subject.mapNotNull { board ->
            val width: String =
                board.string(PenpotScreensExtractor.FileWidthKey) ?: return@mapNotNull null
            PenpotScreenViolation(
                "${board.string("screen")} [${board.string("width")}]",
                PenpotScreenRule.Boards,
                "it is in `${board.string("file")}`, the Penpot file of the `[$width]` boards: " +
                    "rename it, or move it to the file of its width",
            )
        }
}
