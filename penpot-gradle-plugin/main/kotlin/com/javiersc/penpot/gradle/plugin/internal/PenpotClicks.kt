package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * Where a click goes in the prototype of the design: to the screen [screen], or back to the
 * previous one if it is null. [text] is the first text of the layer that is clicked.
 */
internal data class PenpotClickLink(val screen: String?, val text: String?) {
    override fun toString(): String = screen?.let { "`$it`" } ?: "back"
}

/** What a click is instead of a link. */
internal enum class PenpotClickKind {
    External,
    Missing,
    Action,
}

/** A click that leaves the app, or goes to a screen not drawn yet, or is the app's own. */
internal data class PenpotClickAnswer(val kind: PenpotClickKind, val text: String?) {

    /** As Blueprint says it, as `click.outside: Help center`. */
    override fun toString(): String {
        val destination: PenpotDestination =
            when (kind) {
                PenpotClickKind.External -> PenpotDestination.Outside(text.orEmpty())
                PenpotClickKind.Missing -> PenpotDestination.Missing(text)
                PenpotClickKind.Action -> PenpotDestination.Action(text)
            }
        return "`${destination.said}`"
    }

    /** What it says as the documentation of the callback of the click. */
    fun doc(): String =
        when (kind) {
            PenpotClickKind.Action ->
                text?.trim()?.takeIf(String::isNotEmpty)?.let {
                    if (it.last() in ".!?") it else "$it."
                } ?: "an action of the app, and not a navigation."
            PenpotClickKind.External -> "leaves the app to `$text`."
            PenpotClickKind.Missing ->
                text?.let { "goes to `$it`, which isn't drawn yet." }
                    ?: "goes to a screen that isn't drawn yet."
        }

    companion object {
        fun of(interaction: JsonObject): PenpotClickAnswer? =
            when (interaction.string("action")) {
                PenpotScreenLinks.External ->
                    PenpotClickAnswer(PenpotClickKind.External, interaction.string("name"))
                PenpotScreenLinks.Missing ->
                    PenpotClickAnswer(PenpotClickKind.Missing, interaction.string("name"))
                PenpotScreenLinks.App ->
                    PenpotClickAnswer(PenpotClickKind.Action, interaction.string("text"))
                else -> null
            }
    }
}

/** A click of an item of a list: the items are of the caller, but each one has its answer. */
internal data class PenpotItemClick(
    /** The layers down to what is clicked, as `list › row`. */
    val layers: List<String>,
    /** What the item says, to tell it from the other ones. */
    val text: String?,
    val hasLink: Boolean,
    val saysSomething: Boolean,
    val answer: PenpotClickAnswer?,
    /** It is a tab, which goes to a screen or only changes the one where it is. */
    val isTab: Boolean,
) {
    val isAnswered: Boolean
        get() = hasLink || saysSomething || answer != null
}
