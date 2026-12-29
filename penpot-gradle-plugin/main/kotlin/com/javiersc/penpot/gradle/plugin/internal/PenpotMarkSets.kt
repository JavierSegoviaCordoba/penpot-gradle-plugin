package com.javiersc.penpot.gradle.plugin.internal

/** The keys of the marks, by where each one can be written and by what it takes. */
internal object PenpotMarkSets {

    /** The marks that say where a click goes, or why it goes nowhere. */
    val ClickMarks: Set<String> =
        setOf(
            PenpotMarks.Navigate,
            PenpotMarks.State,
            PenpotMarks.External,
            PenpotMarks.Missing,
            PenpotMarks.Action,
        )

    /** The marks of the whole board of a screen. */
    val ScreenMarks: Set<String> =
        setOf(
            PenpotMarks.UnderConstruction,
            PenpotMarks.Title,
            PenpotMarks.Entry,
            PenpotMarks.State,
        )

    /** The marks of a board of a screen that isn't a copy. */
    val BoardMarks: Set<String> =
        setOf(
            PenpotMarks.Scroll,
            PenpotMarks.Calendar,
            PenpotMarks.Glow,
            PenpotMarks.PictureHover,
            PenpotMarks.Navigation,
        ) + ClickMarks

    /** The marks of a layer inside a main that isn't a copy. */
    val LayerMarks: Set<String> =
        setOf(
            PenpotMarks.Clickable,
            PenpotMarks.Glow,
            PenpotMarks.PictureHover,
            PenpotMarks.Scroll,
            PenpotMarks.Spin,
            PenpotMarks.AccessibleName,
        ) + ClickMarks

    /** What only a text can say: what its words are. */
    val WordMarks: Set<String> = setOf(PenpotMarks.Data, PenpotMarks.Text, PenpotMarks.Plural)

    /** What a text does when it doesn't fit. */
    val RoomMarks: Set<String> = setOf(PenpotMarks.Lines, PenpotMarks.Shrink)

    /** The marks of a text. */
    val TextMarks: Set<String> = WordMarks + RoomMarks + ClickMarks

    /** The marks that take no value. */
    val WithoutValue: Set<String> =
        setOf(
            PenpotMarks.ShadowFromImage,
            PenpotMarks.SelectOnFocus,
            PenpotMarks.Spin,
            PenpotMarks.Navigation,
            PenpotMarks.UnderConstruction,
        )

    val Keys: List<String> =
        listOf(
            PenpotMarks.Codegen,
            PenpotMarks.Clickable,
            PenpotMarks.NotClickable,
            PenpotMarks.TextField,
            PenpotMarks.Enter,
            PenpotMarks.Focus,
            PenpotMarks.NotFocusable,
            PenpotMarks.SelectOnFocus,
            PenpotMarks.Key,
            PenpotMarks.Focused,
            PenpotMarks.Error,
            PenpotMarks.Material,
            PenpotMarks.ShadowFromImage,
            PenpotMarks.Glow,
            PenpotMarks.PictureHover,
            PenpotMarks.Scroll,
            PenpotMarks.Lines,
            PenpotMarks.Shrink,
            PenpotMarks.Calendar,
            PenpotMarks.Scaled,
            PenpotMarks.Collapse,
            PenpotMarks.Spin,
            PenpotMarks.Navigation,
            PenpotMarks.UnderConstruction,
            PenpotMarks.Title,
            PenpotMarks.Navigate,
            PenpotMarks.State,
            PenpotMarks.External,
            PenpotMarks.Missing,
            PenpotMarks.Action,
            PenpotMarks.Entry,
            PenpotMarks.AccessibleName,
            PenpotMarks.Data,
            PenpotMarks.Text,
            PenpotMarks.Plural,
        )

    /**
     * The marks that say how a component is generated, so they are only marks of the annotation of
     * its main: a copy can't have them in its name.
     */
    val MainOnly: Set<String> =
        setOf(
            PenpotMarks.Codegen,
            PenpotMarks.NotClickable,
            PenpotMarks.Material,
            PenpotMarks.ShadowFromImage,
            PenpotMarks.Calendar,
            PenpotMarks.Focused,
            PenpotMarks.Error,
            PenpotMarks.Scaled,
        )
}
