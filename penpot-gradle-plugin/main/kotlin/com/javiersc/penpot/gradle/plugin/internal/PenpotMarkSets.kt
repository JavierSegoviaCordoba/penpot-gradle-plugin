package com.javiersc.penpot.gradle.plugin.internal

/** The keys of the marks, by where each one can be written and by what it takes. */
internal object PenpotMarkSets {

    /** The marks whose value has the name of a layer, which keeps its case. */
    val NamedValues: Set<String> =
        setOf(
            "not-clickable",
            "not-focusable",
            "lines",
            "shrink",
            "focused",
            "error",
            "scaled",
            "collapse",
            "navigate",
            "state",
            "external",
            "missing",
            "action",
            "entry",
            "accessible-name",
        )

    /** The marks that say where a click goes, or why it goes nowhere. */
    val ClickMarks: Set<String> =
        setOf(
            PenpotMarks.Navigate,
            PenpotMarks.State,
            PenpotMarks.External,
            PenpotMarks.Missing,
            PenpotMarks.Action,
        )

    /** The words of those marks, which are free text in an annotation without their `@`. */
    val NavigationWords: Set<String> = ClickMarks + PenpotMarks.Entry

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
            PenpotMarks.Navigation,
            PenpotMarks.Data,
            PenpotMarks.Text,
        ) + ClickMarks

    /** The marks of a layer inside a main that isn't a copy. */
    val LayerMarks: Set<String> =
        setOf(
            PenpotMarks.Clickable,
            PenpotMarks.Glow,
            PenpotMarks.Scroll,
            PenpotMarks.Spin,
            PenpotMarks.AccessibleName,
        ) + ClickMarks

    /** The marks of a text. */
    val TextMarks: Set<String> =
        setOf(PenpotMarks.Lines, PenpotMarks.Data, PenpotMarks.Text, PenpotMarks.Plural) +
            ClickMarks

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
            PenpotMarks.Shrink,
            PenpotMarks.Focused,
            PenpotMarks.Error,
            PenpotMarks.Scaled,
        )
}
