package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string

/** The marks that say the same as a click of Blueprint: where it goes, or what the app does. */
internal class BlueprintClickMarks(
    private val reader: BlueprintReader,
    private val screens: BlueprintScreenName,
    private val problems: BlueprintProblems,
) {

    /** What a click on the layer of [place] does, or nothing if nobody has decided it. */
    fun destination(click: BlueprintClick, place: BlueprintPlace): List<BlueprintMark> =
        when (click) {
            is BlueprintClick.Screen -> navigation(click, place)
            is BlueprintClick.Action ->
                listOf(
                    BlueprintMark(
                        PenpotMarks.Action,
                        click.description.oneLine().ifEmpty { null },
                    )
                )
            is BlueprintClick.Link ->
                listOf(BlueprintMark(PenpotMarks.Action, "opens ${click.url.oneLine()}"))
            // The link next to it is the one that comes back
            is BlueprintClick.Outside ->
                listOf(BlueprintMark(PenpotMarks.External, click.name.oneLine())) +
                    click.back?.let { navigation(it, place) }.orEmpty()
            is BlueprintClick.Missing ->
                listOf(BlueprintMark(PenpotMarks.Missing, click.name?.oneLine()))
            is BlueprintClick.Undecided -> emptyList()
        }

    private fun navigation(
        screen: BlueprintClick.Screen,
        place: BlueprintPlace,
    ): List<BlueprintMark> {
        val board: BlueprintLayer? = reader.find(screen.id, place.layer.file)
        val isScreen: Boolean = board != null && !reader.see(board).isNotScreen
        if (board != null && isScreen) return screens.navigation(board)
        if (board != null) {
            problems.fault(
                place,
                "its click goes to `${board.name}`, and Blueprint says that it isn't a screen: " +
                    "choose another one, or turn off `Not a screen` in that board",
            )
        }
        // Without its board in the design, the generation says that it goes nowhere
        return listOf(BlueprintMark(PenpotMarks.Navigate, screens.plain(screen.name)))
    }

    fun clickable(role: PenpotClickable?): BlueprintMark =
        BlueprintMark(PenpotMarks.Clickable, (role ?: PenpotClickable.Button).value)

    /** If the annotation of a main can say what a click does: what the app does is of each copy. */
    fun isOfMain(click: BlueprintClick): Boolean =
        when (click) {
            is BlueprintClick.Screen,
            is BlueprintClick.Outside,
            is BlueprintClick.Missing -> true
            is BlueprintClick.Action,
            is BlueprintClick.Link,
            is BlueprintClick.Undecided -> false
        }

    /** Tells that nobody has decided what a click does, unless the prototype of Penpot says it. */
    fun undecided(place: BlueprintPlace) {
        if (goesByPrototype(place.layer)) return
        problems.fault(
            place,
            "nobody has decided what its click does: choose its screen, or what the app does",
        )
    }

    /** If [layer] has a link of the prototype that goes back, or to a board that is a screen. */
    private fun goesByPrototype(layer: BlueprintLayer): Boolean =
        layer.json
            .objects("interactions")
            .filter { it.string("eventType") == "click" }
            .any { link ->
                when (link.string("actionType")) {
                    "prev-screen",
                    "close-overlay" -> true
                    "navigate",
                    "open-overlay",
                    "toggle-overlay" ->
                        link
                            .string("destination")
                            ?.let { reader.find(it, layer.file) }
                            ?.let { !reader.see(it).isNotScreen } == true
                    else -> false
                }
            }
}
