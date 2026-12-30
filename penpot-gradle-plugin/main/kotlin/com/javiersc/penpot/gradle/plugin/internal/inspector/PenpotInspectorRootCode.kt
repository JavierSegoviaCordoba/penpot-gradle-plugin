package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The call that an app draws itself in, with the inspector over it. */
internal object PenpotInspectorRootCode {

    val Code: String =
        """
        |import androidx.compose.foundation.layout.Arrangement
        |import androidx.compose.foundation.layout.Box
        |import androidx.compose.foundation.layout.Column
        |import androidx.compose.foundation.layout.Spacer
        |import androidx.compose.foundation.layout.fillMaxSize
        |import androidx.compose.foundation.layout.padding
        |import androidx.compose.runtime.Composable
        |import androidx.compose.runtime.CompositionLocalProvider
        |import androidx.compose.runtime.LaunchedEffect
        |import androidx.compose.runtime.getValue
        |import androidx.compose.runtime.key
        |import androidx.compose.runtime.mutableStateOf
        |import androidx.compose.runtime.remember
        |import androidx.compose.runtime.setValue
        |import androidx.compose.runtime.withFrameNanos
        |import androidx.compose.ui.Alignment
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.focus.FocusRequester
        |import androidx.compose.ui.focus.focusProperties
        |import androidx.compose.ui.focus.focusRequester
        |import androidx.compose.ui.focus.focusTarget
        |import androidx.compose.ui.focus.onFocusChanged
        |import androidx.compose.ui.input.key.onPreviewKeyEvent
        |import androidx.compose.ui.platform.LocalDensity
        |import androidx.compose.ui.platform.LocalWindowInfo
        |import androidx.compose.ui.platform.WindowInfo
        |import androidx.compose.ui.unit.Dp
        |import androidx.compose.ui.unit.IntOffset
        |import androidx.compose.ui.unit.IntRect
        |import androidx.compose.ui.unit.IntSize
        |import androidx.compose.ui.unit.LayoutDirection
        |import androidx.compose.ui.unit.dp
        |import androidx.compose.ui.window.Popup
        |import androidx.compose.ui.window.PopupPositionProvider
        |import androidx.compose.ui.window.PopupProperties
        |
        |/**
        | * The inspector of the design over [content], the whole app: a floating button, or Alt+I, opens a
        | * menu with the screen, and with it a click on a component gives its links to Penpot and
        | * Storybook, and an issue of GitHub already filled in.
        | *
        | * It is only in this build, as it runs with `-Ppenpot.inspector=true`. In the other ones it only
        | * draws [content].
        | */
        |@Composable
        |public fun PenpotInspector(content: @Composable () -> Unit) {
        |    val inspector: PenpotInspectorState = remember { PenpotInspectorState() }
        |    PenpotInspectorKeys(inspector) {
        |        CompositionLocalProvider(LocalPenpotInspector provides inspector, content = content)
        |    }
        |    // A layer that opens later, as a dialog, is over the inspector, which opens again over it
        |    key(inspector.pieces.layer) { PenpotInspectorWindow(inspector) }
        |}
        |
        |/**
        | * Gives the keys to the [inspector] before [content]. They only arrive where the focus is, so while
        | * nothing of [content] has it an empty layer does.
        | */
        |@Composable
        |private fun PenpotInspectorKeys(inspector: PenpotInspectorState, content: @Composable () -> Unit) {
        |    val window: WindowInfo = LocalWindowInfo.current
        |    val keys: FocusRequester = remember { FocusRequester() }
        |    var hasFocus: Boolean by remember { mutableStateOf(false) }
        |    var isContentFocused: Boolean by remember { mutableStateOf(false) }
        |    LaunchedEffect(hasFocus, window.isWindowFocused) {
        |        if (hasFocus || !window.isWindowFocused) return@LaunchedEffect
        |        // The app can give it to a field when it starts
        |        withFrameNanos {}
        |        if (!hasFocus) keys.requestFocus()
        |    }
        |    Box(
        |        modifier =
        |            Modifier.onPreviewKeyEvent(inspector::onKey).onFocusChanged {
        |                hasFocus = it.hasFocus
        |            },
        |        propagateMinConstraints = true,
        |    ) {
        |        Spacer(
        |            Modifier.focusRequester(keys)
        |                // The tab key goes through the app as without the inspector
        |                .focusProperties { canFocus = !isContentFocused }
        |                .focusTarget()
        |        )
        |        Box(
        |            modifier = Modifier.onFocusChanged { isContentFocused = it.hasFocus },
        |            propagateMinConstraints = true,
        |        ) {
        |            content()
        |        }
        |    }
        |}
        |
        |/** What the [inspector] draws, over the app: its corner, or the whole window while it is needed. */
        |@Composable
        |private fun PenpotInspectorWindow(inspector: PenpotInspectorState) {
        |    val isWhole: Boolean = inspector.isOverApp
        |    val margin: Dp = PenpotInspectorStyle.Margin
        |    val space: Int = with(LocalDensity.current) { margin.roundToPx() }
        |    Popup(
        |        popupPositionProvider = PenpotInspectorCorner(if (isWhole) 0 else space),
        |        onDismissRequest = inspector::back,
        |        properties =
        |            PopupProperties(
        |                focusable = isWhole,
        |                dismissOnClickOutside = false,
        |                clippingEnabled = false,
        |            ),
        |    ) {
        |        if (!isWhole) {
        |            Column(
        |                verticalArrangement = Arrangement.spacedBy(16.dp),
        |                horizontalAlignment = Alignment.End,
        |            ) {
        |                if (inspector.mode == PenpotInspectorMode.Menu) PenpotInspectorMenu(inspector)
        |                PenpotInspectorToggle(inspector)
        |            }
        |        } else {
        |            PenpotInspectorKeys(inspector) {
        |                Box(Modifier.fillMaxSize()) {
        |                    if (inspector.mode == PenpotInspectorMode.Inspecting) {
        |                        PenpotInspectorChoice(inspector)
        |                    }
        |                    PenpotInspectorToggle(
        |                        inspector,
        |                        Modifier.align(Alignment.BottomEnd).padding(margin),
        |                    )
        |                    inspector.issue?.let { PenpotIssueForm(it, onClose = inspector::back) }
        |                }
        |            }
        |        }
        |    }
        |}
        |
        |/** At the bottom end corner of the window, [margin] pixels away from its edges. */
        |private data class PenpotInspectorCorner(val margin: Int) : PopupPositionProvider {
        |    override fun calculatePosition(
        |        anchorBounds: IntRect,
        |        windowSize: IntSize,
        |        layoutDirection: LayoutDirection,
        |        popupContentSize: IntSize,
        |    ): IntOffset {
        |        val end: Int = windowSize.width - popupContentSize.width - margin
        |        return IntOffset(
        |            x = if (layoutDirection == LayoutDirection.Ltr) end else margin,
        |            y = windowSize.height - popupContentSize.height - margin,
        |        )
        |    }
        |}
        |"""
            .trimMargin()
}
