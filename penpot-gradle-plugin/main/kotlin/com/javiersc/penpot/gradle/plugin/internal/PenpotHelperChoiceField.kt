package com.javiersc.penpot.gradle.plugin.internal

/**
 * A field to choose from, as `field.type` `choice` says: a click anywhere on it, and Enter, space
 * or the down arrow on its text, open its list.
 */
internal fun choiceArea(prefix: String): String =
    ChoiceArea.changing("DesignClick", "${prefix}Click")
        .changing("designClick", "${prefix.replaceFirstChar(Char::lowercaseChar)}Click")

private val ChoiceArea: String =
    """
    |/**
    | * A field to choose from opens its list with a click anywhere on it, also on its text, and with
    | * Enter, space or the down arrow. What is clicked inside, as its arrow, keeps its own click. The
    | * list goes next to all of the field.
    | */
    |@Composable
    |private fun Modifier.choiceArea(isText: Boolean, enabled: Boolean, onOpen: () -> Unit): Modifier {
    |    val field: DesignClickField = remember { DesignClickField() }
    |    val open: () -> Unit by rememberUpdatedState {
    |        field.opens()
    |        onOpen()
    |    }
    |    val placed: Modifier = designClickField(field, isField = !isText)
    |    if (!enabled) return placed
    |    // The text would take the click to place its cursor, so it is asked before it
    |    val pass: PointerEventPass = if (isText) PointerEventPass.Initial else PointerEventPass.Main
    |    return placed
    |        .pointerHoverIcon(PointerIcon.Hand, overrideDescendants = isText)
    |        .pointerInput(isText) {
    |            awaitEachGesture {
    |                val down = awaitFirstDown(requireUnconsumed = !isText, pass = pass)
    |                if (isText) down.consume()
    |                waitForUpOrCancellation(pass)?.let {
    |                    it.consume()
    |                    open()
    |                }
    |            }
    |        }
    |        .onPreviewKeyEvent { event ->
    |            val opens: Boolean = isText && event.key in OpeningKeys
    |            if (opens && event.type == KeyEventType.KeyDown) open()
    |            opens
    |        }
    |}
    |
    |private val OpeningKeys: Set<Key> =
    |    setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionDown)
    |"""
        .trimMargin()

internal val ChoiceAreaImports: List<String> =
    listOf(
        "androidx.compose.foundation.gestures.awaitEachGesture",
        "androidx.compose.foundation.gestures.awaitFirstDown",
        "androidx.compose.foundation.gestures.waitForUpOrCancellation",
        "androidx.compose.runtime.Composable",
        "androidx.compose.runtime.getValue",
        "androidx.compose.runtime.remember",
        "androidx.compose.runtime.rememberUpdatedState",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.input.key.Key",
        "androidx.compose.ui.input.key.KeyEventType",
        "androidx.compose.ui.input.key.key",
        "androidx.compose.ui.input.key.onPreviewKeyEvent",
        "androidx.compose.ui.input.key.type",
        "androidx.compose.ui.input.pointer.PointerEventPass",
        "androidx.compose.ui.input.pointer.PointerIcon",
        "androidx.compose.ui.input.pointer.pointerHoverIcon",
        "androidx.compose.ui.input.pointer.pointerInput",
    )
