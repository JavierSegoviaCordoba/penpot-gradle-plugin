package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The [click] on a copy whole, whose component isn't clicked, with the effects of the clicks of the
 * components: see [PenpotClickEffects].
 */
internal fun PenpotScreenWriter.ownClick(
    api: PenpotComponentApi,
    copy: JsonObject,
    role: String,
    click: String,
): String {
    val shape: String? =
        api.parameters.firstOrNull { it.name == "shape" }?.default?.takeIf { "when" !in it }
    val look: PenpotClickEffects.Look =
        clickLook(api, copy) ?: PenpotClickEffects.Look(PenpotClickEffects.Kind.Around)
    return ownClick(
        look = look,
        shape = shape.takeIf { look.kind != PenpotClickEffects.Kind.Circle },
        role = role,
        click = click,
    )
}

internal fun PenpotScreenWriter.ownClick(
    look: PenpotClickEffects.Look,
    shape: String?,
    role: String,
    click: String,
): String {
    if (shape?.startsWith("RoundedCornerShape") == true) {
        imports += "androidx.compose.foundation.shape.RoundedCornerShape"
    }
    if (shape == "CircleShape") {
        imports += "androidx.compose.foundation.shape.CircleShape"
    }
    if (shape == "RectangleShape") {
        imports += "androidx.compose.ui.graphics.RectangleShape"
    }
    imports += "androidx.compose.ui.graphics.Color"
    val prefix: String = generator.theme.removeSuffix("Theme")
    return "then(${PenpotClickEffects.click(prefix)}(enabled = true, " +
        "kind = ${PenpotClickEffects.kind(prefix, look.kind)}, content = Color.Unspecified" +
        look.flags.joinToString("") { ", $it = true" } +
        "${shape?.let { ", shape = $it" }.orEmpty()}) { effects -> " +
        "Modifier.clickable(${role}interactionSource = null, indication = effects, " +
        "onClick = $click) })"
}

/**
 * The click of a copy whose component isn't clicked: the `@clickable` in its name, or a link of the
 * prototype that starts at it. Null without one.
 */
internal fun PenpotScreenWriter.ownClickable(
    node: JsonObject,
    api: PenpotComponentApi,
): PenpotClickable? {
    val own: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks)
    own.clickable?.let {
        return it
    }
    val isClicked: Boolean =
        api.marks.clickable != null || api.parameters.any { it.name == ClickCallback }
    return PenpotClickable.Plain.takeIf { !isClicked && hasLink(node) }
}

/** If the name of the copy [node] says that it isn't clicked, with `@not-clickable`. */
internal fun PenpotScreenWriter.isNotClickable(node: JsonObject): Boolean =
    PenpotMarks.ofCopy(node.strings("marks"), generator.customMarks).isNotClickable

internal fun PenpotScreenWriter.hasLink(layer: JsonObject): Boolean =
    layer.objects("interactions").any {
        it.string("event") == null && PenpotScreenLinks.ProblemKey !in it
    }

/** The callback of the click on the layer [node], a copy or a board, as code. */
internal fun PenpotScreenWriter.clickOf(node: JsonObject, path: List<String>): String {
    val own = ScreenLeaf(path, ClickCallback, "() -> Unit", "{}")
    val leaf: ScreenLeaf = if (literal > 0) itemClick(node, own) else own
    if (literal == 0) {
        val link: PenpotClickLink? = link(node, leaf)
        val other: PenpotClickLink? = variantLinks[leaf.key]
        if (link != null && other != null && other.screen != link.screen) {
            problem(
                PenpotScreenRule.Names,
                "the layers named `${path.last()}` link to $other and to $link: give each one a name of its own",
            )
        }
        variantClicks += leaf.key
        link?.let { variantLinks[leaf.key] = it }
    }
    imports += "androidx.compose.foundation.clickable"
    return placeholder(leaf)
}

/** The click of a [board] of the screen with a link of the prototype, as a card. */
internal fun PenpotScreenWriter.boardClick(board: JsonObject): String? {
    val look: PenpotClickEffects.Look = boardLook(board) ?: return null
    return ownClick(
        look = look,
        shape = shape(board) ?: "RectangleShape".takeIf { isSeen(board) },
        role = "",
        click = clickOf(board, listOf(board.string("name").orEmpty())),
    )
}

/** What the effects of the click of a [board] with a link cover, or null without a link. */
internal fun PenpotScreenWriter.boardLook(board: JsonObject): PenpotClickEffects.Look? {
    if (!hasLink(board)) return null
    fun texts(layer: JsonObject): Boolean =
        layer.string("type") == "text" || layer.objects("children").any(::texts)
    val size: List<Double> = listOfNotNull(board.double("width"), board.double("height"))
    val isIcon: Boolean =
        !texts(board) && size.size == 2 && PenpotClickEffects.isIconSized(size[0], size[1])
    val padding: JsonObject? = board.child("layoutPadding")
    fun hasSpace(vararg keys: String): Boolean = keys.all {
        (padding?.double(it) ?: 0.0) >= ClickPadding
    }
    val kind: PenpotClickEffects.Kind =
        when {
            isSeen(board) -> PenpotClickEffects.Kind.Layer
            isIcon -> PenpotClickEffects.Kind.Circle
            else -> PenpotClickEffects.Kind.Around
        }
    val isAround: Boolean = kind == PenpotClickEffects.Kind.Around
    return PenpotClickEffects.Look(
        kind = kind,
        hasSides = isAround && hasSpace("p2", "p4"),
        hasTops = isAround && hasSpace("p1", "p3"),
    )
}
