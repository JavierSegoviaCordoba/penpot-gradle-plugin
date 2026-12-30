package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string

/** What the generation knows of a click of Blueprint: where it goes, or what the app does. */
internal class BlueprintClickFacts(
    private val reader: BlueprintReader,
    private val screens: BlueprintScreenName,
    private val problems: BlueprintProblems,
) {

    /** What a click on the layer of [place] does, or nothing if nobody has decided it. */
    fun destination(click: BlueprintClick, place: BlueprintPlace): List<PenpotDestination> =
        when (click) {
            is BlueprintClick.Screen -> listOf(screen(click, place))
            is BlueprintClick.Action ->
                listOf(PenpotDestination.Action(click.description.oneLine().ifEmpty { null }))
            is BlueprintClick.Link ->
                listOf(PenpotDestination.Action("opens ${click.url.oneLine()}"))
            // The screen next to it is the one that comes back
            is BlueprintClick.Outside ->
                listOfNotNull(
                    PenpotDestination.Outside(click.name.oneLine()),
                    click.back?.let { screen(it, place) },
                )
            is BlueprintClick.Missing ->
                listOf(PenpotDestination.Missing(click.name?.oneLine()?.ifEmpty { null }))
            is BlueprintClick.Undecided -> emptyList()
        }

    private fun screen(screen: BlueprintClick.Screen, place: BlueprintPlace): PenpotDestination {
        val board: BlueprintLayer? = reader.find(screen.id, place.layer.file)
        val isScreen: Boolean = board != null && !reader.see(board).isNotScreen
        if (board != null && isScreen) return screens.destination(board)
        if (board != null) {
            problems.fault(
                place,
                "its click goes to `${board.name}`, and Blueprint says that it isn't a screen: " +
                    "choose another one, or turn off `Not a screen` in that board",
            )
        }
        // Without its board in the design, the generation says that it goes nowhere
        return PenpotDestination.Screen(screens.plain(screen.name))
    }

    fun clickable(role: PenpotClickable?): PenpotFact =
        PenpotFact.Click(role ?: PenpotClickable.Button)

    /** If a component says what a click on its copies does: what the app does is of each copy. */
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
