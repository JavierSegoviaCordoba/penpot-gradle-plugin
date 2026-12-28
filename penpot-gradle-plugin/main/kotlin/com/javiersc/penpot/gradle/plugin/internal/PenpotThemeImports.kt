package com.javiersc.penpot.gradle.plugin.internal

internal object ThemeImports {
    const val TextSelection = "androidx.compose.foundation.text.selection.TextSelectionColors"
    const val LocalTextSelection =
        "androidx.compose.foundation.text.selection.LocalTextSelectionColors"
    const val Color = "androidx.compose.ui.graphics.Color"
    const val Shadow = "androidx.compose.ui.graphics.shadow.Shadow"
    const val Dp = "androidx.compose.ui.unit.Dp"
    const val DpExt = "androidx.compose.ui.unit.dp"
    const val DpOffset = "androidx.compose.ui.unit.DpOffset"
    const val TextUnit = "androidx.compose.ui.unit.TextUnit"
    const val Sp = "androidx.compose.ui.unit.sp"
    const val Em = "androidx.compose.ui.unit.em"
    const val FontWeight = "androidx.compose.ui.text.font.FontWeight"
    const val FontFamily = "androidx.compose.ui.text.font.FontFamily"
    const val TextStyle = "androidx.compose.ui.text.TextStyle"
    const val TextDecoration = "androidx.compose.ui.text.style.TextDecoration"
    const val LineHeightStyle = "androidx.compose.ui.text.style.LineHeightStyle"
    const val RoundToInt = "kotlin.math.roundToInt"
    const val Composable = "androidx.compose.runtime.Composable"
    const val CompositionLocalProvider = "androidx.compose.runtime.CompositionLocalProvider"
    const val Immutable = "androidx.compose.runtime.Immutable"
    const val ProvidableCompositionLocal = "androidx.compose.runtime.ProvidableCompositionLocal"
    const val ReadOnlyComposable = "androidx.compose.runtime.ReadOnlyComposable"
    const val Remember = "androidx.compose.runtime.remember"
    const val StaticCompositionLocalOf = "androidx.compose.runtime.staticCompositionLocalOf"
    const val IsSystemInDarkTheme = "androidx.compose.foundation.isSystemInDarkTheme"
    const val RoundedCornerShape = "androidx.compose.foundation.shape.RoundedCornerShape"
    const val MaterialTheme = "androidx.compose.material3.MaterialTheme"
    const val LightColorScheme = "androidx.compose.material3.lightColorScheme"
    const val DarkColorScheme = "androidx.compose.material3.darkColorScheme"
    const val Typography = "androidx.compose.material3.Typography"
    const val Shapes = "androidx.compose.material3.Shapes"
}

internal val Material3ColorSlots: List<String> =
    listOf(
        "primary",
        "onPrimary",
        "primaryContainer",
        "onPrimaryContainer",
        "inversePrimary",
        "secondary",
        "onSecondary",
        "secondaryContainer",
        "onSecondaryContainer",
        "tertiary",
        "onTertiary",
        "tertiaryContainer",
        "onTertiaryContainer",
        "background",
        "onBackground",
        "surface",
        "onSurface",
        "surfaceVariant",
        "onSurfaceVariant",
        "surfaceTint",
        "inverseSurface",
        "inverseOnSurface",
        "error",
        "onError",
        "errorContainer",
        "onErrorContainer",
        "outline",
        "outlineVariant",
        "scrim",
        "surfaceBright",
        "surfaceContainer",
        "surfaceContainerHigh",
        "surfaceContainerHighest",
        "surfaceContainerLow",
        "surfaceContainerLowest",
        "surfaceDim",
        "primaryFixed",
        "primaryFixedDim",
        "onPrimaryFixed",
        "onPrimaryFixedVariant",
        "secondaryFixed",
        "secondaryFixedDim",
        "onSecondaryFixed",
        "onSecondaryFixedVariant",
        "tertiaryFixed",
        "tertiaryFixedDim",
        "onTertiaryFixed",
        "onTertiaryFixedVariant",
    )

internal val Material3TypographySlots: List<String> =
    listOf("display", "headline", "title", "body", "label")
        .flatMap { style -> listOf("Large", "Medium", "Small").map { size -> "$style$size" } }
        .let { slots -> slots + slots.map { "${it}Emphasized" } }

internal val Material3ShapeSlots: List<String> =
    listOf(
        "extraSmall",
        "small",
        "medium",
        "large",
        "largeIncreased",
        "extraLarge",
        "extraLargeIncreased",
        "extraExtraLarge",
    )

/**
 * The Penpot group whose tokens fill the Material 3 slots by their exact names, as
 * `material.color.surface-container-low`, `material.typography.display-large` or
 * `material.shape.extra-small`, before the tokens whose names only look like a slot.
 */
internal const val Material3Group: String = "material"
