package com.javiersc.penpot.gradle.plugin.internal

/** `#RGB`, `#RRGGBB`, `#RRGGBBAA`, `rgb(r, g, b)` and `rgba(r, g, b, a)`, as `0xAARRGGBB`. */
internal fun parseColorOrNull(text: String): Long? {
    val value: String = text.trim()
    if (value.startsWith("#")) {
        val hex: String = value.removePrefix("#")
        val full: String =
            when (hex.length) {
                3,
                4 -> hex.map { "$it$it" }.joinToString("")
                6,
                8 -> hex
                else -> return null
            }
        val rgb: Long = full.take(6).toLongOrNull(16) ?: return null
        val alpha: Long =
            if (full.length == 8) full.substring(6).toLongOrNull(16) ?: return null else 0xFF
        return (alpha shl 24) or rgb
    }
    val match: MatchResult =
        Regex(
                """^rgba?\(\s*([^,\s]+)\s*,\s*([^,\s]+)\s*,\s*([^,\s)]+)\s*(?:,\s*([^,\s)]+)\s*)?\)$"""
            )
            .find(value) ?: return null
    val channels: List<Long> =
        match.groupValues.subList(1, 4).map { it.toDoubleOrNull()?.toLong() ?: return null }
    if (channels.any { it !in 0..255 }) return null
    val alphaText: String = match.groupValues[4]
    val alpha: Long =
        if (alphaText.isEmpty()) 0xFF
        else {
            val fraction: Double =
                if (alphaText.endsWith("%"))
                    (alphaText.removeSuffix("%").toDoubleOrNull() ?: return null) / 100
                else alphaText.toDoubleOrNull() ?: return null
            kotlin.math.round(fraction.coerceIn(0.0, 1.0) * 255).toLong()
        }
    return (alpha shl 24) or (channels[0] shl 16) or (channels[1] shl 8) or channels[2]
}
