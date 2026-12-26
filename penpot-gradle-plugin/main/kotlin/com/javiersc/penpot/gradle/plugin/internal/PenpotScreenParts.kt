package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The parts of the boards of the [screens] when one screen changes to another one: each layer, or a
 * whole board of layers if no other screen has any of them. A part that both screens draw in the
 * same place, as the menu, stays still, and the other ones fade, so the two contents are never seen
 * at once. The generated code compares the places, as the ones of the design aren't known.
 */
internal class PenpotScreenParts(screens: List<JsonObject>) {

    private val pages: List<JsonObject> = screens.filter {
        PenpotOverlayKind.of(it.string("screen").orEmpty()) == null
    }

    /** The keys of the layers of each board, by its screen and its width. */
    private val keysOfPages: Map<Pair<String, String>, Set<String>> = pages.associate {
        (it.string("screen").orEmpty() to it.string("width").orEmpty()) to
            it.child("root")?.let(::keys).orEmpty()
    }

    /** The keys of the parts that several screens have, by the width of their boards. */
    private val shared: Map<String, Set<String>> =
        pages
            .groupBy { it.string("width").orEmpty() }
            .mapValues { (_, boards) ->
                boards
                    .flatMap { it.child("root")?.let(::keys).orEmpty() }
                    .groupingBy { it }
                    .eachCount()
                    .filterValues { it > 1 }
                    .keys
            }

    /** If the screens of [width] have something in common, so what changes between them fades. */
    fun hasShared(width: String): Boolean = shared[width].orEmpty().isNotEmpty()

    /** If a [layer] of a board of [width] is only the place of several parts. */
    fun isOnlyPlace(layer: JsonObject, width: String): Boolean =
        isContainer(layer) && keys(layer).any { it in shared[width].orEmpty() }

    /** What a [layer] of a board of [width] is, if another screen has it too. */
    fun shared(layer: JsonObject, width: String): String? =
        key(layer).takeIf { it in shared[width].orEmpty() }

    /**
     * The screens under [screen] that it opens, as the detail of a row: the ones that don't have
     * the layer that is clicked. A tab, or an entry of a menu, is in its two screens, which are at
     * the same level.
     */
    fun details(screen: String): Set<String> {
        val opened: MutableSet<String> = linkedSetOf()
        val sameLevel: MutableSet<String> = linkedSetOf()
        for (page: JsonObject in pages) {
            if (page.string("screen") != screen) continue
            val width: String = page.string("width").orEmpty()
            fun visit(layer: JsonObject) {
                for (child: JsonObject in layer.objects("children")) {
                    if (isContainer(child)) visit(child)
                    else {
                        targets(child).forEach { target ->
                            val keys: Set<String> = keysOfPages[target to width] ?: return@forEach
                            (if (key(child) in keys) sameLevel else opened) += target
                        }
                    }
                }
            }
            page.child("root")?.let(::visit)
        }
        return opened - sameLevel - screen
    }

    /** The screens that a click on [layer], or on any layer inside it, goes to. */
    private fun targets(layer: JsonObject): List<String> =
        if (layer.flag("hidden") == true) emptyList()
        else
            layer.objects("interactions").mapNotNull { it.string("screen") } +
                layer.objects("children").flatMap(::targets)

    /** The keys of the layers that may be parts inside [layer]. */
    private fun keys(layer: JsonObject): Set<String> =
        layer
            .objects("children")
            .filter { it.flag("hidden") != true }
            .flatMap { child ->
                if (isContainer(child)) keys(child) + key(child) else setOf(key(child))
            }
            .toSet()

    /**
     * What [layer] is: its component and its texts, without the values of its variants, as the tab
     * that is chosen is another one in each screen.
     */
    private fun key(layer: JsonObject): String {
        val name: String =
            layer.child("copy")?.string("component") ?: layer.string("name").orEmpty().trim()
        val texts: String = texts(layer).joinToString("|")
        return if (texts.isEmpty()) name else "$name #${texts.hashCode().toUInt().toString(Radix)}"
    }

    private fun texts(layer: JsonObject): List<String> =
        if (layer.flag("hidden") == true) emptyList()
        else listOfNotNull(layer.string("text")) + layer.objects("children").flatMap(::texts)

    /** A board that shows nothing of its own, whose layers aren't the items of a list. */
    private fun isContainer(layer: JsonObject): Boolean =
        layer.child("copy") == null &&
            layer.string("layout") == "flex" &&
            SeenKeys.none { (layer.double(it) ?: 0.0) > 0 } &&
            layer.objects("interactions").isEmpty() &&
            layer.strings("marks").isEmpty() &&
            layer.objects("children").isNotEmpty() &&
            layer.objects("children").none { "[]" in it.string("name").orEmpty() }

    private companion object {
        private val SeenKeys: List<String> = listOf("fills", "strokes", "shadows")

        private const val Radix: Int = 36
    }
}
