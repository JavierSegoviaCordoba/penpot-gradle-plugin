package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import kotlinx.serialization.json.JsonObject

/** The one list of the rules of the plugin: a new rule is a file and a line here. */
internal class PenpotBuiltInRules : PenpotRuleSet {

    override val id: String = "penpot"

    override val patterns: List<PenpotRule<PenpotPatternsSubject, String>> =
        listOf(UnmatchedPatternRule)

    override val components: List<PenpotComponentCheck> =
        listOf(
            NameRule,
            RepeatedComponentRule,
            VariantPropertiesRule,
            InteractionStateRule,
            VariantNamesRule,
            // The rest read what it says, which has to be right
            ComponentFactsRule,
            CodeFieldStatesRule,
            DrawnStatesRule,
            FocusedTokenRule,
            ErrorTextRule,
            FieldStateChangesRule,
            MaterialThemeRule,
            CalendarVariantsRule,
            CalendarFactsRule,
            LayerFactsRule,
            LinesRule,
            ShrinkRule,
            CollapseRule,
            SpinRule,
            NotClickableRule,
            NotFocusableRule,
            RootClickRule,
            SelectionRule,
            VariantMeaningRule,
        )

    override val skippedComponents: List<PenpotRule<PenpotComponent, PenpotComponentViolation>> =
        listOf(SkippedComponentFactsRule)

    override val values: List<PenpotRule<PenpotComponent, String>> = listOf(PlaceholderValueRule)

    override val drawnComponents:
        List<PenpotRule<PenpotDrawnComponentSubject, PenpotComponentViolation>> =
        listOf(ShadowFromImageRule)

    override val variants: List<PenpotRule<PenpotVariantGroups, String>> =
        listOf(MissingVariantsRule)

    override val clickBoxes: List<PenpotRule<PenpotClickBoxSubject, String>> = listOf(ClickBoxRule)

    override val results: List<PenpotRule<PenpotResultSubject, PenpotComponentViolation>> =
        listOf(NotGeneratedDependencyRule, SameComposableNameRule)

    override val drawings: List<PenpotRule<PenpotDrawnComponent, PenpotComponentViolation>> =
        listOf(DrawingFactsRule)

    override val icons: List<PenpotRule<PenpotIconSubject, PenpotComponentViolation>> =
        listOf(IconColorRule, IconDrawingRule)

    override val drawingNames:
        List<PenpotRule<PenpotDrawingNameSubject, PenpotComponentViolation>> =
        listOf(DrawingNameRule)

    override val tokens: List<PenpotRule<Set<String>, PenpotScreenViolation>> =
        listOf(BreakpointTokenRule)

    override val boardFiles: List<PenpotRule<List<JsonObject>, PenpotScreenViolation>> =
        listOf(BoardFileWidthRule, SameScreenFileRule)

    override val notices: List<PenpotRule<PenpotNoticeSubject, PenpotScreenViolation>> =
        listOf(UnderConstructionNoticeRule)

    override val screenBoards: List<PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation>> =
        listOf(OverlayBoardWidthRule, DuplicatedBoardRule)

    override val screenFacts: List<PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation>> =
        listOf(ScreenFactsRule, ScreenTitleRule)

    override val boards: List<PenpotRule<PenpotBoardSubject, String>> =
        listOf(PenpotOverlayExits, PenpotLinksOverClicks)

    override val wrongLinks: List<PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation>> =
        listOf(WrongLinkRule)

    override val lostLinks: List<PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation>> =
        listOf(LinkOutsideClickRule)

    override val links: List<PenpotRule<PenpotLinkSubject, PenpotScreenViolation>> =
        listOf(LinkAcrossWidthsRule)

    override val copyChanges: List<PenpotRule<PenpotCopyChangeSubject, PenpotScreenViolation>> =
        listOf(CopyChangeRule)

    override val clickAnswers: List<PenpotRule<PenpotClickSubject, PenpotScreenViolation>> =
        listOf(ClickAnswerRule)

    override val clickWarnings: List<PenpotRule<PenpotClickSubject, String>> =
        listOf(CloseWithoutLinkRule)

    override val clicks: List<PenpotRule<PenpotClickSubject, PenpotScreenViolation>> =
        listOf(UnlinkedClickRule)

    override val missingScreens:
        List<PenpotRule<PenpotMissingClickSubject, PenpotScreenViolation>> =
        listOf(MissingScreenRule)

    override val itemClicks: List<PenpotRule<PenpotItemClickSubject, PenpotScreenViolation>> =
        listOf(ItemClickRule)

    override val navigation: List<PenpotRule<PenpotNavigationGraph, PenpotScreenViolation>> =
        listOf(UnopenedScreenRule, StateScreenRule)

    override val loosePieces: List<PenpotRule<PenpotLoosePiecesSubject, PenpotScreenViolation>> =
        listOf(PenpotLoosePieces)
}
