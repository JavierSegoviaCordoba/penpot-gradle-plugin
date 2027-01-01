package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The width of the [board] of a dialog or a menu is the one of a sizing token, or of its layers:
 * one that is fixed without a token is as wide as the window in the app, so it is a violation. A
 * menu may be as wide as a narrow window, as a phone.
 */
internal fun PenpotScreenWriter.checkOverlayWidth(board: JsonObject) {
    val kind: PenpotOverlayKind = boardKind ?: return
    if (kind != PenpotOverlayKind.Dialog && kind != PenpotOverlayKind.Menu) return
    val width: Double = board.double("width") ?: return
    if (!isFixedWithoutToken(board, horizontal = true)) return
    val isMenu: Boolean = kind == PenpotOverlayKind.Menu
    if (isMenu && !isWideBoard && width >= PenpotMenus.NarrowestWindow) return
    val apply: String = generator.hints.apply(PenpotTokenHints.Kind.Size, width, to = "its width")
    val fix: String = if (isMenu) "make it hug its content or $apply" else apply
    problem(
        PenpotScreenRule.Sizes,
        "the ${kind.suffix} has a fixed width, ${width.format()}, without a sizing token, so it " +
            "would be as wide as the window: $fix",
    )
}
