package com.javiersc.penpot.gradle.plugin.internal

/**
 * How a field changes when it gets the focus, from the value of its mark `@focused`: the [variant]
 * that draws it, as `state = typing`, the number token with the milliseconds of the change, its
 * [duration], as `motion.fast`, or both, as `state = typing | motion.fast`.
 */
internal data class PenpotFocusedChange(val variant: PenpotStateVariant?, val duration: String?) {

    /** The value of its mark. */
    val value: String = listOfNotNull(variant?.value, duration).joinToString(" $Separator ")

    companion object {
        private const val Separator: String = "|"

        /** What the [value] of a mark says, or null if it isn't valid. */
        fun of(value: String?): PenpotFocusedChange? {
            val parts: List<String> = value.orEmpty().split(Separator).map(String::trim)
            if (parts.any(String::isEmpty)) return null
            val variants: List<PenpotStateVariant> = parts.mapNotNull(PenpotStateVariant::of)
            val durations: List<String> = parts.filter { PenpotStateVariant.of(it) == null }
            if (variants.size > 1 || durations.size > 1) return null
            return PenpotFocusedChange(variants.singleOrNull(), durations.singleOrNull())
        }
    }
}
