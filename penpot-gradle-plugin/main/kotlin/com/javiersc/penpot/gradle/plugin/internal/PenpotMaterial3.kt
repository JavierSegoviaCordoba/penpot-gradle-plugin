package com.javiersc.penpot.gradle.plugin.internal

/** A theme of a Penpot theme group, as `Material` of `Style`. */
internal data class PenpotThemeSelection(val group: String, val theme: String)

/**
 * The official components of Material 3 that a component can be in the theme of Material 3, as
 * `NavigationBar`, and what each one needs from the Penpot component.
 */
internal enum class PenpotMaterial3Component(
    /** The name of its composable. */
    val officialName: String,
    /** It takes the color of the background of the root. */
    val needsContainer: Boolean = false,
    /** Its content is the items of a list. */
    val needsList: Boolean = false,
    /** What the component has to be clicked as. */
    val clickable: PenpotClickable? = null,
    /** The name of the layer of its icon, which is the parameter. */
    val icon: String? = null,
    /** The name of the layer of its text, which is the parameter. */
    val text: String? = null,
    /** The name of the layer whose fill is the color of what shows that it is selected. */
    val indicator: String? = null,
) {
    NavigationBar(officialName = "NavigationBar", needsContainer = true, needsList = true),
    NavigationBarItem(
        officialName = "NavigationBarItem",
        clickable = PenpotClickable.Tab,
        icon = "icon",
        text = "label",
        indicator = "indicator",
    );

    companion object {
        fun of(name: String?): PenpotMaterial3Component? = entries.firstOrNull {
            it.officialName.equals(name, ignoreCase = true)
        }
    }
}

/** A component that is an official one in the theme of Material 3, and what it doesn't use. */
internal data class PenpotOfficialComponent(
    val component: String,
    val official: String,
    /** The tokens of the design that the official component has no parameter for. */
    val unusedTokens: List<String>,
)

/** The call to an official component, with the parameters of the Penpot one as its arguments. */
internal sealed interface PenpotMaterial3Call {

    val imports: List<String>

    /** The style parameters of the component that it uses, as `containerColor`. */
    val styles: Set<String>

    /** The style parameters of its layers that it uses, as `labelTextStyle`. */
    val layerStyles: Set<String>

    /** The variant parameters that it reads, as `state`. */
    val variants: Set<String>

    /** The body of the composable, which takes the `modifier`. */
    val body: String
}

/** `NavigationBar`, with each item of the list [items] in an equal part of its row. */
internal class PenpotNavigationBarCall(
    private val containerColor: String,
    private val items: String,
    private val item: String,
) : PenpotMaterial3Call {

    override val imports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.layout.WindowInsets",
            "androidx.compose.material3.NavigationBar",
        )

    override val styles: Set<String> = setOf(containerColor)

    override val layerStyles: Set<String> = emptySet()

    override val variants: Set<String> = emptySet()

    override val body: String =
        """
        |    NavigationBar(
        |        modifier = modifier,
        |        containerColor = $containerColor,
        |        // The design has no insets: the place of the bar gives them
        |        windowInsets = WindowInsets(0, 0, 0, 0),
        |    ) {
        |        $items.forEach {
        |            Box(
        |                modifier = Modifier.weight(1f),
        |            ) {
        |                $item(it)
        |            }
        |        }
        |    }
        |"""
            .trimMargin()
}

/** `NavigationBarItem`, with the colors and the text style of the design. */
internal class PenpotNavigationBarItemCall(
    private val selected: String,
    /** The composable that draws the icons, as `SampleIcon`. */
    private val iconFunction: String,
    private val icon: String,
    /** The stroke of the icon, as `1.dp`, or null if it is the one that its size gives it. */
    private val iconStroke: String?,
    private val iconColor: String,
    /** The size of the icon, as `Modifier.size(…)`, or null if the design has none. */
    private val iconModifier: String?,
    private val label: String,
    private val labelColor: String,
    private val labelStyle: String,
    /** How the text of the design grows, as `maxLines = 1`. */
    private val labelArguments: List<String>,
    private val indicatorColor: String,
    override val styles: Set<String>,
    override val layerStyles: Set<String>,
    override val variants: Set<String>,
) : PenpotMaterial3Call {

    override val imports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Row",
            "androidx.compose.material3.LocalContentColor",
            "androidx.compose.material3.NavigationBarItem",
            "androidx.compose.material3.NavigationBarItemDefaults",
            "androidx.compose.material3.Text",
        )

    override val body: String = buildString {
        appendLine("    // It is an item of a row, so it has its own, wherever it is placed")
        appendLine("    Row(")
        appendLine("        modifier = modifier,")
        appendLine("    ) {")
        appendLine("        NavigationBarItem(")
        appendLine("            selected = $selected,")
        appendLine("            onClick = onClick ?: {},")
        appendLine("            icon = {")
        appendLine("                $iconFunction(")
        appendLine("                    imageVector = $icon,")
        appendLine("                    tint = LocalContentColor.current,")
        iconModifier?.let { appendLine("                    modifier = $it,") }
        iconStroke?.let { appendLine("                    stroke = $it,") }
        appendLine("                )")
        appendLine("            },")
        appendLine("            enabled = enabled && onClick != null,")
        appendLine("            label = {")
        appendLine("                Text(")
        appendLine("                    text = $label,")
        appendLine("                    style = $labelStyle,")
        labelArguments.forEach { appendLine("                    $it,") }
        appendLine("                )")
        appendLine("            },")
        appendLine("            colors =")
        appendLine("                NavigationBarItemDefaults.colors(")
        appendLine("                    selectedIconColor = $iconColor,")
        appendLine("                    selectedTextColor = $labelColor,")
        appendLine("                    indicatorColor = $indicatorColor,")
        appendLine("                    unselectedIconColor = $iconColor,")
        appendLine("                    unselectedTextColor = $labelColor,")
        // The design has no color for it, and the one of Material isn't a token
        appendLine("                    disabledIconColor = $iconColor,")
        appendLine("                    disabledTextColor = $labelColor,")
        appendLine("                ),")
        appendLine("            interactionSource = interactionSource,")
        appendLine("        )")
        appendLine("    }")
    }
}
