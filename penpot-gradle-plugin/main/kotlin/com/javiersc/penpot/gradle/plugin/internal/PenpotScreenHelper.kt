package com.javiersc.penpot.gradle.plugin.internal

/** What the code of a screen calls and is written next to it only if something in it does. */
internal enum class PenpotScreenHelper {
    /** The bars pinned over a board: `PenpotScreenBars`. */
    Bars,
    /** The keys of a copy do something: see [PenpotKeyboard.OnKey]. */
    Keys,
    /** A layer spreads its layers with a gap: `PenpotScreenMinimumGap`. */
    MinimumGap,
    /** A board has a stroke only at some sides: `penpotScreenSideBorder`. */
    SideBorder,
    /** A copy turns: see [PenpotSpin]. */
    Spin,
}
