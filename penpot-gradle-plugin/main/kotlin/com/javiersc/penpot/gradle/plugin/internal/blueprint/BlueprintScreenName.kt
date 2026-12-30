package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.double

/**
 * The names of the boards of the screens, as `Orders · Paid (dialog) [wide]`, and what else they
 * are.
 */
internal class BlueprintScreenName(private val reader: BlueprintReader) {

    /** The name of a [board], with what Blueprint says of its screen, or its own one. */
    fun of(board: BlueprintLayer): String {
        val screen: BlueprintScreen = reader.see(board).find<BlueprintScreen>() ?: return board.name
        val suffix: MatchResult? = Suffix.find(board.name)
        val width: String =
            when (screen.size) {
                // One board for every width: the generation draws it where there isn't another one
                BlueprintScreen.Size.Both -> suffix?.groupValues?.get(1) ?: widthOf(board)
                else -> screen.size.value
            }
        val name: String = nameOf(screen)
        val kind: String =
            when (screen.opens) {
                BlueprintScreen.Opens.Page -> ""
                // The first version of Blueprint had no drawer, and the name of the board said it
                BlueprintScreen.Opens.Panel ->
                    if (isNamedDrawer(board)) " (${PenpotOverlayKind.Drawer.suffix})"
                    else " (panel)"
                else -> " (${screen.opens.value})"
            }
        val state: String = screen.state?.let { "$Separator${it.oneLine()}" }.orEmpty()
        return "$name$state$kind [$width]"
    }

    /** What Blueprint says of the screen of a [board], besides its name and its width. */
    fun facts(board: BlueprintLayer): PenpotFacts {
        val screen: BlueprintScreen =
            reader.see(board).find<BlueprintScreen>() ?: return PenpotFacts.None
        return PenpotFacts(
            listOfNotNull(
                screen.state?.let { PenpotScreenFact.State(nameOf(screen), it.oneLine()) },
                screen.title?.let { PenpotScreenFact.Title(it.oneLine()) },
                PenpotScreenFact.OpenedFromOutside(screen.opener?.oneLine()?.ifEmpty { null })
                    .takeIf { screen.isOpenedFromOutside },
                PenpotScreenFact.UnderConstruction.takeIf { screen.isUnderConstruction },
            )
        )
    }

    /** A click that goes to the screen, or to the state of one, of a [board]. */
    fun destination(board: BlueprintLayer): PenpotDestination {
        val state: PenpotScreenFact.State? = facts(board).state
        return if (state == null) PenpotDestination.Screen(of(board).replace(Suffix, "").trim())
        else PenpotDestination.Screen(state.screen, state.name)
    }

    /** The [written] name of a screen, without what else the name of its board can say. */
    fun plain(written: String): String =
        PenpotOverlayKind.withoutKind(written.replace(Suffix, "").oneLine()).trim()

    private fun nameOf(screen: BlueprintScreen): String {
        val name: String = plain(screen.name)
        val state: String = screen.state?.oneLine() ?: return name
        // The name of a board that is a state has it too
        return name.removeSuffix("$Separator$state").trim()
    }

    private fun widthOf(board: BlueprintLayer): String =
        if ((board.json.double("width") ?: 0.0) < WideFrom) "narrow" else "wide"

    companion object {
        /** The width at the end of the name of a board. */
        val Suffix: Regex = PenpotScreensExtractor.SuffixRegex

        /** If the name of a [board] says that it is a drawer, as `Menu (drawer) [narrow]`. */
        fun isNamedDrawer(board: BlueprintLayer): Boolean =
            PenpotOverlayKind.of(board.name.replace(Suffix, ""))?.second == PenpotOverlayKind.Drawer

        private const val Separator: String = " · "

        /** From this width Blueprint takes a board as the one of a window, and not of a phone. */
        private const val WideFrom: Double = 600.0
    }
}

/** A free text in one line. */
internal fun String.oneLine(): String = replace(Regex("""\s+"""), " ").trim()
