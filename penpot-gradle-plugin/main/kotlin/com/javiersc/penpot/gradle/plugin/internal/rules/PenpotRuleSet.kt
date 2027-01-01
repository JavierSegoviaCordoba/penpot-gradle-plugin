package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import kotlinx.serialization.json.JsonObject

/**
 * Rules that go together, as a rule set of detekt, with a list for each thing that they look at.
 * The rules of a list run in its order, which is the one of the reports.
 *
 * The sets are in [PenpotRules]: it is what a `ServiceLoader` would fill, with a class like
 * [PenpotBuiltInRules] in each jar that adds some.
 */
internal interface PenpotRuleSet {

    /** Its fixed name, as `penpot`. */
    val id: String

    /** Over the `include` and `exclude` of the build. */
    val patterns: List<PenpotRule<PenpotPatternsSubject, String>>
        get() = emptyList()

    /** Over a component, before it is drawn. */
    val components: List<PenpotComponentCheck>
        get() = emptyList()

    /** Over a component that is written by hand. */
    val skippedComponents: List<PenpotRule<PenpotComponent, PenpotComponentViolation>>
        get() = emptyList()

    /** Over the values of the variants of a component, for warnings. */
    val values: List<PenpotRule<PenpotComponent, String>>
        get() = emptyList()

    /** Over a component with its variants drawn. */
    val drawnComponents: List<PenpotRule<PenpotDrawnComponentSubject, PenpotComponentViolation>>
        get() = emptyList()

    /** Over the variants that the composable tells apart, for warnings. */
    val variants: List<PenpotRule<PenpotVariantGroups, String>>
        get() = emptyList()

    /** Over the components that are clicked whole, for warnings. */
    val clickBoxes: List<PenpotRule<PenpotClickBoxSubject, String>>
        get() = emptyList()

    /** Over each drawn component among the other ones. */
    val results: List<PenpotRule<PenpotResultSubject, PenpotComponentViolation>>
        get() = emptyList()

    /** Over an icon or an image of the theme. */
    val drawings: List<PenpotRule<PenpotDrawnComponent, PenpotComponentViolation>>
        get() = emptyList()

    /** Over the variants of an icon with one name. */
    val icons: List<PenpotRule<PenpotIconSubject, PenpotComponentViolation>>
        get() = emptyList()

    /** Over the name that the code reads an icon or an image by. */
    val drawingNames: List<PenpotRule<PenpotDrawingNameSubject, PenpotComponentViolation>>
        get() = emptyList()

    /** Over the names of the tokens of the design system. */
    val tokens: List<PenpotRule<Set<String>, PenpotScreenViolation>>
        get() = emptyList()

    /** Over all the boards of the screens. */
    val boardFiles: List<PenpotRule<List<JsonObject>, PenpotScreenViolation>>
        get() = emptyList()

    /** Over the notice of the screens under construction. */
    val notices: List<PenpotRule<PenpotNoticeSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over the boards of one screen, before they are drawn. */
    val screenBoards: List<PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over what the boards of one screen say. */
    val screenFacts: List<PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over a finished board, for warnings. */
    val boards: List<PenpotRule<PenpotBoardSubject, String>>
        get() = emptyList()

    /** Over the links of a drawn board that can't be followed. */
    val wrongLinks: List<PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over the links of a drawn board that go nowhere. */
    val lostLinks: List<PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over the links of a click in every width. */
    val links: List<PenpotRule<PenpotLinkSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over the changes by hand of the copies. */
    val copyChanges: List<PenpotRule<PenpotCopyChangeSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over what a click does instead of a link. */
    val clickAnswers: List<PenpotRule<PenpotClickSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over a click that says nothing, for warnings. */
    val clickWarnings: List<PenpotRule<PenpotClickSubject, String>>
        get() = emptyList()

    /** Over a click that says nothing. */
    val clicks: List<PenpotRule<PenpotClickSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over a click whose screen isn't drawn yet. */
    val missingScreens: List<PenpotRule<PenpotMissingClickSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over a click of an item of a list. */
    val itemClicks: List<PenpotRule<PenpotItemClickSubject, PenpotScreenViolation>>
        get() = emptyList()

    /** Over where the screens open from. */
    val navigation: List<PenpotRule<PenpotNavigationGraph, PenpotScreenViolation>>
        get() = emptyList()

    /** Over what the screens paint by themselves. */
    val loosePieces: List<PenpotRule<PenpotLoosePiecesSubject, PenpotScreenViolation>>
        get() = emptyList()
}
