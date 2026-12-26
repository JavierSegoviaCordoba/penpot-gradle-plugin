package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotLayerStyles
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/**
 * What the boards of the screens paint by themselves, out of the copies: a card, the box of a list,
 * a divider. It has to be a component, even when it is in one place, as nobody can tell later that
 * two pieces drawn by hand were the same one once one of them has changed.
 *
 * The board of a screen paints its own background, and the boards inside it only place what they
 * have. A text and a photo are content, and a layer with the color that is already behind it paints
 * nothing that is seen.
 */
internal object PenpotLoosePieces : PenpotRule<PenpotLoosePiecesSubject, PenpotScreenViolation> {

    override val id: String = "loose-piece"

    override fun check(subject: PenpotLoosePiecesSubject): List<PenpotScreenViolation> =
        check(subject.screens, subject.mains)

    /** The loose pieces of the [screens], with the component that each one is, if it exists. */
    fun check(
        screens: List<JsonObject>,
        mains: Map<String, List<JsonObject>>,
    ): List<PenpotScreenViolation> {
        val pieces: List<Piece> = screens.flatMap(::pieces)
        val places: Map<String, List<Piece>> = pieces.groupBy { it.look }
        val library = Library(mains)
        return pieces.map { piece ->
            PenpotScreenViolation(
                screen = piece.board,
                rule = PenpotScreenRule.Components,
                message =
                    "`${piece.layer.last()}` is drawn by hand in the screen, with its own " +
                        "${piece.paints.joinToString(" and ")}: " +
                        advice(piece, places.getValue(piece.look), library),
                layer = piece.layer,
            )
        }
    }

    private fun advice(piece: Piece, same: List<Piece>, library: Library): String {
        library.equalTo(piece)?.let {
            return "$it draws the same, so place a copy of it"
        }
        library.likeIt(piece)?.let {
            return "$it has the same content, so place a copy of it, or add a variant if it lacks this look"
        }
        val boards: List<String> = same.map { it.board }.distinct() - piece.board
        val others: String =
            when {
                boards.isEmpty() -> ""
                boards.size <= ShownBoards ->
                    ", as it is also in ${boards.joinToString(" and ") { "`$it`" }}"
                else -> ", as it is also in `${boards.first()}` and ${boards.size - 1} more boards"
            }
        return "make a component of it, and place a copy$others"
    }

    /** The mains of the library, by what they draw. */
    private class Library(mains: Map<String, List<JsonObject>>) {
        private val looks: MutableMap<String, MutableSet<String>> = sortedMapOf()
        private val contents: MutableMap<String, MutableSet<String>> = sortedMapOf()

        init {
            mains.forEach { (component, variants) ->
                variants.forEach { variant ->
                    val main: JsonObject = variant.child("root") ?: variant
                    looks.getOrPut(look(main), ::sortedSetOf) += component
                    contents.getOrPut(content(main), ::sortedSetOf) += component
                }
            }
        }

        /** A box with only texts isn't one of the components that have a box with texts. */
        fun equalTo(piece: Piece): String? =
            names(looks[piece.look].takeIf { piece.hasCopies || piece.content == Empty })

        fun likeIt(piece: Piece): String? =
            names(contents[piece.content].takeIf { piece.hasCopies })

        private fun names(components: Set<String>?): String? =
            components
                ?.takeIf { it.size in 1..ShownComponents }
                ?.joinToString(" or ") { "the component `$it`" }
    }

    private class Piece(
        val board: String,
        val layer: List<String>,
        val paints: List<String>,
        val look: String,
        val content: String,
    ) {
        val hasCopies: Boolean
            get() = CopyStart in content
    }

    /** The outermost pieces of a [screen]: what is inside one goes with it to its component. */
    private fun pieces(screen: JsonObject): List<Piece> {
        val root: JsonObject = screen.child("root") ?: return emptyList()
        val board = "${screen.string("screen")} [${screen.string("width")}]"
        val found: MutableList<Piece> = mutableListOf()
        fun visit(layer: JsonObject, path: List<String>, behind: String?) {
            if (layer.isCopy() || layer.string("type") == "text") return
            val paints: List<String> = paints(layer, behind)
            if (paints.isNotEmpty()) {
                found += Piece(board, path, paints, look(layer), content(layer))
                return
            }
            val under: String? = color(layer) ?: behind
            layer.shown().forEach { visit(it, path + it.string("name").orEmpty(), under) }
        }
        root.shown().forEach { visit(it, listOf(it.string("name").orEmpty()), color(root)) }
        return found
    }

    /** What a [layer] paints that is seen over the color [behind] it. */
    private fun paints(layer: JsonObject, behind: String?): List<String> = buildList {
        val color: String? = color(layer)
        if (color != null && color != behind) add("background")
        if ("strokes" in layer) add("border")
        if ("shadows" in layer) add("shadow")
    }

    /** The color of a [layer], as its token or its value, null without one or with a photo. */
    private fun color(layer: JsonObject): String? =
        when {
            "image" in layer || "fills" !in layer -> null
            else ->
                layer.child("appliedTokens")?.string("fill")
                    ?: layer.string(PenpotLayerStyles.FillColorKey)
                    ?: "fills"
        }

    /** What a [layer] draws, with its own paint. */
    private fun look(layer: JsonObject): String {
        val tokens: JsonObject? = layer.child("appliedTokens")
        val paint: List<String?> =
            listOf(
                color(layer),
                tokens?.string("r1"),
                tokens?.string("strokeColor") ?: "strokes".takeIf { it in layer },
                tokens?.string("shadow") ?: "shadows".takeIf { it in layer },
            )
        return "${paint.joinToString("|") { it.orEmpty() }}${content(layer)}"
    }

    /**
     * What a [layer] has inside, whichever the number of times and the order: a list of three rows
     * and one of eight are the same. A board that only places one kind of thing says nothing.
     */
    private fun content(layer: JsonObject): String =
        layer.shown().map(::part).distinct().sorted().joinToString(prefix = "(", postfix = ")")

    private fun part(layer: JsonObject): String {
        layer.child("copy")?.let {
            return "$CopyStart${it.string("component")}>"
        }
        val type: String = layer.string("type").orEmpty()
        if (type != "frame") return type
        val parts: List<String> = layer.shown().map(::part).distinct()
        val isPlain: Boolean = paints(layer, behind = null).isEmpty()
        return if (isPlain) parts.singleOrNull() ?: content(layer) else look(layer)
    }

    private fun JsonObject.isCopy(): Boolean = "copy" in this || "component" in this

    private fun JsonObject.shown(): List<JsonObject> =
        objects("children").filterNot { it.flag("hidden") == true }

    private const val CopyStart: String = "<"

    /** The [content] of a layer without layers, as a divider. */
    private const val Empty: String = "()"

    private const val ShownBoards: Int = 2

    private const val ShownComponents: Int = 3
}

/** The boards of the screens, and the mains of the library. */
internal class PenpotLoosePiecesSubject(
    val screens: List<JsonObject>,
    val mains: Map<String, List<JsonObject>>,
)
