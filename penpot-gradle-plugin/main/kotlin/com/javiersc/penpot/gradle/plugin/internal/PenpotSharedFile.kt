package com.javiersc.penpot.gradle.plugin.internal

/**
 * A file that the generated composables share, which is only written if one of them uses it: what
 * writes a call of one of its functions says so.
 */
internal enum class PenpotSharedFile {
    /** The text of the design: see [PenpotBaseText]. */
    BaseText,
    /** What reacts to the pointer over a component: see [PenpotHoverAreas]. */
    HoverAreas,
    /** The glow of a picture: see [PenpotPictureGlow]. */
    PictureGlow,
    /** The parts of a screen that change with it: see [PenpotScreenNavigationCode]. */
    ScreenParts,
    /** Where the letters of the texts of the screens rest: see [PenpotTextBaseline]. */
    TextBaseline,
    /** The width of the texts of the screens: see [PenpotTextWidth]. */
    TextWidth,
}
