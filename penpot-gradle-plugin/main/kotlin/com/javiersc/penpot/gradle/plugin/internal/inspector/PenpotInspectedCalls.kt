package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.toPascalName

/** What the code of the components and the screens has in a build with the inspector. */
internal object PenpotInspectedCalls {

    /** The object with the components of the design. */
    const val Components: String = "PenpotInspectedComponents"

    /** The object with the boards of the screens and the overlays. */
    const val Screens: String = "PenpotInspectedScreens"

    /**
     * The first lines of the composable [function] of a component. Its `modifier` goes to its root
     * layer in every one of its forms, so this is the only place that has to say what it is.
     */
    fun component(function: String): String = buildString {
        appendLine("    @Suppress(\"NAME_SHADOWING\")")
        appendLine("    val modifier: Modifier = modifier.penpotInspected($Components.$function)")
    }

    /** The [modifier] of the board of [width] of the screen that [function] draws. */
    fun screen(modifier: String, function: String, width: String): String =
        "$modifier.penpotInspected($Screens.${screen(function, width)})"

    /** The name of that board in [Screens]. */
    fun screen(function: String, width: String): String = "$function${width.toPascalName()}"
}
