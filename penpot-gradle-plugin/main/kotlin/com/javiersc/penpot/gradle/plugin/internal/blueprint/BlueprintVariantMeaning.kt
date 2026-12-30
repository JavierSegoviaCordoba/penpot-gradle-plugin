package com.javiersc.penpot.gradle.plugin.internal.blueprint

/** The part of a progress track that fills it, along its [side]. */
internal enum class BlueprintProgress(val side: String) : BlueprintPart {
    Width("width"),
    Height("height"),
}

/**
 * What the variants of a component mean: the one that is [selected] and the one that is [disabled],
 * as `checked = yes`, and the properties that are [chosenByApp] in the copies.
 */
internal data class BlueprintVariantMeaning(
    val selected: String? = null,
    val disabled: String? = null,
    val chosenByApp: Set<String> = emptySet(),
) : BlueprintPart
