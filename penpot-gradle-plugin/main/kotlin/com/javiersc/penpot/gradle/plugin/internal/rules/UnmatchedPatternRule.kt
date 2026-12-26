package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig.Companion.isIn

/** Each `include` and `exclude` of the build matches some component. */
internal object UnmatchedPatternRule : PenpotRule<PenpotPatternsSubject, String> {

    override val id: String = "unmatched-pattern"

    override fun check(subject: PenpotPatternsSubject): List<String> =
        listOf("include" to subject.includes, "exclude" to subject.excludes).flatMap {
            (function, patterns) ->
            patterns
                .filter { pattern -> subject.names.none { it.isIn(pattern) } }
                .map { pattern -> "`$function(\"$pattern\")` matches no Penpot component" }
        }
}
