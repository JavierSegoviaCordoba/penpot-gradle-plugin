package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/**
 * The way out of the overlays in the design: a layer that closes them or that goes to a screen. The
 * generated overlays close with a click outside, with Escape and with the back of the device, which
 * nobody sees, so a design without one is said.
 */
internal object PenpotOverlayExits : PenpotRule<PenpotBoardSubject, String> {

    override val id: String = "overlay-exit"

    override fun check(subject: PenpotBoardSubject): List<String> =
        listOfNotNull(missing(subject.name, subject.board))

    private val CloseWords: Set<String> = setOf("close", "cancel", "dismiss")

    private val Word: Regex = Regex("""[\p{L}\p{Nd}]+""")

    private val BackActions: Set<String> = setOf("back", "close-overlay")

    /** The last of [layers], the names of the layers down to one that is clicked, says `close`. */
    fun isCloseName(layers: List<String>): Boolean =
        layers.lastOrNull().orEmpty().let { name ->
            Word.findAll(name.lowercase()).any { it.value in CloseWords }
        }

    /** Why nobody sees how to leave [board], named [name], if it is an overlay without an exit. */
    fun missing(name: String, board: JsonObject): String? {
        val (_, kind: PenpotOverlayKind) = PenpotOverlayKind.of(name) ?: return null
        // Everybody closes a menu with a click outside
        if (kind == PenpotOverlayKind.Menu) return null
        if (board.child("root")?.let(::hasExit) != false) return null
        return "$name [${board.string("width")}]: nothing in it closes the ${kind.suffix} or goes to a screen, so only a click outside, Escape and going back close it: give its close button the interaction `Close overlay`"
    }

    private fun hasExit(layer: JsonObject): Boolean =
        layer.objects("interactions").any { interaction ->
            interaction.string("action") in BackActions ||
                interaction.string("screen")?.let { PenpotOverlayKind.of(it) == null } == true
        } || layer.objects("children").any(::hasExit)
}
