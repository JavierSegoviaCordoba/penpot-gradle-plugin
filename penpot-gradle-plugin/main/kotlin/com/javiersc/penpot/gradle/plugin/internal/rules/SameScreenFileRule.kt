package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenFiles
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** Each screen has a file of its own in the project. */
internal object SameScreenFileRule : PenpotRule<List<JsonObject>, PenpotScreenViolation> {

    override val id: String = "same-screen-file"

    override fun check(subject: List<JsonObject>): List<PenpotScreenViolation> {
        fun JsonObject.board(): String = "${string("screen")} [${string("width")}]"
        return subject
            .groupBy(PenpotScreenFiles::path)
            .filterValues { same -> same.distinctBy { it.string("screen") }.size > 1 }
            .map { (path, same) ->
                val names: String =
                    same.map { it.board() }.distinct().joinToString(" and ") { "`$it`" }
                PenpotScreenViolation(
                    same.first().board(),
                    PenpotScreenRule.Boards,
                    "$names have the same file, `$path`: rename one",
                )
            }
    }
}
