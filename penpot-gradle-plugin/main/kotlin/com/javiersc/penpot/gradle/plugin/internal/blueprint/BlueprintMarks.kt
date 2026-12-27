package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotCopyMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotLinkMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextMarks

/** A mark that a part of Blueprint is for the generation, as `@enter: next`. */
internal data class BlueprintMark(val key: String, val value: String? = null) {

    val text: String = PenpotMarks.mark(key, value)
}

/**
 * How the marks of the name of a layer, or of the annotation of a main, change: the ones with the
 * [replaced] keys go away, and the [added] ones are written.
 */
internal class BlueprintEdit {

    private val replaced: MutableSet<String> = mutableSetOf()

    private val dropped: MutableList<(String) -> Boolean> = mutableListOf()

    private val added: MutableSet<BlueprintMark> = linkedSetOf()

    /** The layer is a list, whose name says it with `[]`. */
    var isList: Boolean = false

    /** The texts of a copy only have the marks of their names if somebody gave them the name. */
    var isRenamed: Boolean = false

    val isEmpty: Boolean
        get() = replaced.isEmpty() && dropped.isEmpty() && added.isEmpty() && !isList

    fun replace(keys: Collection<String>) {
        replaced += keys
    }

    /** Only the marks that are as [isDropped] says go away, and not all the ones with their key. */
    fun drop(isDropped: (String) -> Boolean) {
        dropped += isDropped
    }

    fun add(marks: Collection<BlueprintMark>) {
        added += marks
    }

    fun add(mark: BlueprintMark): Unit = add(listOf(mark))

    /** The [name] of a layer with its new marks. */
    fun name(name: String, isText: Boolean): String {
        if (isEmpty) return name
        val written = BlueprintName(name, isText)
        val base: String =
            if (isList && !written.base.endsWith(ListSuffix)) written.base + ListSuffix
            else written.base
        return (listOf(base) + kept(written.marks) + added.map { it.text })
            .filter(String::isNotEmpty)
            .joinToString(" ")
    }

    /** The [annotation] of a main with its new marks, each one in its line. */
    fun annotation(annotation: String): String {
        if (isEmpty) return annotation
        return (kept(annotation.lines()) + added.map { it.text }).joinToString("\n").trim()
    }

    /** The [marks], or lines, that stay. */
    private fun kept(marks: List<String>): List<String> {
        val new: Set<String> = added.map { it.text }.toSet()
        return marks.filter { mark ->
            PenpotMarks.keysOf(listOf(mark)).none { it in replaced } &&
                dropped.none { it(mark) } &&
                mark.trim() !in new
        }
    }

    private companion object {
        const val ListSuffix: String = "[]"
    }
}

/** The name of a layer, apart from the marks that it can have. */
internal class BlueprintName(name: String, isText: Boolean) {

    /** The name without marks, as the generation reads it. */
    val base: String

    val marks: List<String>

    init {
        val links = PenpotLinkMarks(name)
        // Penpot names a text after what it says, which can have an `@` that isn't a mark
        if (isText) {
            val text = PenpotTextMarks(links.name)
            base = text.name
            marks = text.marks + links.marks
        } else {
            val other = PenpotCopyMarks(links.name)
            base = other.name
            marks = other.marks + links.marks
        }
    }
}
