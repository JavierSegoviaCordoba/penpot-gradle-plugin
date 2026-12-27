package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.said
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonObject

/** A screen has one title. */
internal object ScreenTitleRule : PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation> {

    override val id: String = "screen-title"

    override fun check(subject: PenpotScreenBoardsSubject): List<PenpotScreenViolation> {
        val titles: Map<String, List<JsonObject>> =
            subject.variants
                .groupBy { PenpotMarks.ofScreen(it.strings("marks")).title.orEmpty() }
                .filterKeys(String::isNotEmpty)
        if (titles.size <= 1) return emptyList()
        val written: String =
            titles.entries.joinToString(" and ") { (title, boards) ->
                val board: JsonObject = boards.first()
                "`${PenpotMarks.said(PenpotMarks.Title, title)}` in `[${board.string("width")}]`"
            }
        return listOf(
            PenpotScreenViolation(
                subject.reported,
                PenpotScreenRule.Boards,
                "it has $written, and a screen has one title: write the same one, or keep one",
            )
        )
    }
}
