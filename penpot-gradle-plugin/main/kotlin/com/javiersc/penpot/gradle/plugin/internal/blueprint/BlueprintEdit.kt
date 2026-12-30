package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts

/**
 * What a layer or a component says of itself, over what the layer that it copies says: the facts of
 * the [replaced] parts go away, and the [added] ones take the place of the ones about the same.
 */
internal class BlueprintEdit {

    private val replaced: MutableSet<BlueprintKey> = mutableSetOf()

    private val added: MutableSet<PenpotFact> = linkedSetOf()

    /** The layer is a list, whose name says it with `[]`. */
    var isList: Boolean = false

    fun replace(part: BlueprintKey) {
        replaced += part
    }

    fun add(facts: Collection<PenpotFact>) {
        added += facts
    }

    fun add(fact: PenpotFact): Unit = add(listOf(fact))

    /** The facts of the layer, which copies one with the facts of [origin]. */
    fun facts(origin: PenpotFacts = PenpotFacts.None): PenpotFacts =
        PenpotFacts(added.toList()).over(origin.without { it.part in replaced })

    /** The [name] of the layer, with the end of the ones of the lists. */
    fun name(name: String): String =
        if (isList && !name.endsWith(ListSuffix)) name + ListSuffix else name

    private companion object {
        const val ListSuffix: String = "[]"
    }
}
