package com.javiersc.penpot.gradle.plugin.internal.rules

/**
 * A check of the design, as a rule of detekt: it reads a [S], what it looks at, and says what is
 * wrong as a list of [F], empty if nothing is. It changes nothing and draws nothing, and each one
 * is in its own file. [PenpotRuleSet] registers them.
 */
internal interface PenpotRule<in S, out F> {

    /** Its fixed name, as `enum-entry`. */
    val id: String

    /**
     * What this one finds makes what comes after it unreadable, so the rules after it in its list
     * don't run.
     */
    val stopsTheRest: Boolean
        get() = false

    fun check(subject: S): List<F>
}

/** What the rules find in [subject], in their order: see [PenpotRule.stopsTheRest]. */
internal fun <S, F> List<PenpotRule<S, F>>.check(subject: S): List<F> {
    val found: MutableList<F> = mutableListOf()
    for (rule in this) {
        val ofRule: List<F> = rule.check(subject)
        found += ofRule
        if (ofRule.isNotEmpty() && rule.stopsTheRest) break
    }
    return found
}
