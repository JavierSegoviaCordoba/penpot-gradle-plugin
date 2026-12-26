package com.javiersc.penpot.gradle.plugin.internal

/** The radius keys of Penpot and the corners of `RoundedCornerShape`. */
internal val RadiusCorners: List<Pair<String, String>> =
    listOf("r1" to "topStart", "r2" to "topEnd", "r3" to "bottomEnd", "r4" to "bottomStart")

/** The parameters that a method of the JVM can have, with the ones that Compose adds. */
internal const val ScreenMaxSlots: Int = 255
/** The parameters of a screen that fit in [ScreenMaxSlots]. */
internal const val MaxParameters: Int = 222
internal const val BarsFile: String = "PenpotScreenBars.kt"

/** The file of the strokes of some sides of the boards of the screens. */
internal const val SideBorderFile: String = "PenpotScreenSideBorder.kt"

/** The file of the arrangement of the screens that spreads layers with a gap. */
internal const val MinimumGapFile: String = "PenpotScreenMinimumGap.kt"
internal const val StatusBarMark: String = "status-bar"
internal const val NavigationBarMark: String = "navigation-bar"

/**
 * The mark of a spacer as high as the bars pinned over the start or the end of the content of a
 * screen, which the board draws so the content isn't under them, and the screen takes from the
 * height of the bars.
 */
internal const val BarInsetMark: String = "bar-inset"
internal const val IconsGroup: String = "Icons"
internal const val ImagesGroup: String = "Images"
internal const val IconName: String = "name"
/** The type of the items of a list, as `TRows` for `List<TRows>`. */
internal val ListType: Regex = Regex("""List<(T\w+)>\??""")

/** The fill of a progress track in the documentation of its fraction. */
internal val FillName: Regex = Regex("""that `([^`]+)` fills""")
internal const val CursorText: String = "|"

/** The callbacks of a click on a component whole. */
/** The state of a checkbox or a switch of a screen, next to its `onCheckedChange`. */
internal const val CheckedParameter: String = "checked"
internal val RootClicks: Set<String> = setOf(ClickCallback, "onCheckedChange")
/** The layer of a component that is clicked, in the documentation of its callback. */
internal val LayerClick: Regex = Regex("""^called on a click on `([^`]+)`""")
/** The start of the code of a parameter of the screen. */
internal const val LeafMark: String = "\u0001"

/** The place of a value of an item of a list that the design doesn't give. */
internal const val NoSample: String = "\u0002"
/** The parameter of a component with the shape of its corners. */
internal const val ShapeParameter: String = "shape"
/** The parameter of a component with the color of its background. */
internal const val ContainerColorParameter: String = "containerColor"

/** The parameter of a text field that keeps its text on one line. */
internal const val SingleLineParameter: String = "singleLine"

/** The width of a layer that gives way in its row: see `markYieldingLayer`. */
internal const val Shrink: String = "weight(1f, fill = false)"
internal const val SelectOnFocusParameter: String = "selectOnFocus"
internal const val FieldValueParameter: String = "value"
internal const val FieldChangeParameter: String = "onValueChange"
internal const val VisualTransformationParameter: String = "visualTransformation"
internal const val KeyboardOptionsParameter: String = "keyboardOptions"
internal const val KeyboardActionsParameter: String = "keyboardActions"
internal const val PasswordTransformationImport: String =
    "androidx.compose.ui.text.input.PasswordVisualTransformation"

/** The focus requester of the copy marked with `@focus: start`, in a board. */
internal const val StartFocus: String = "startFocus"

/** Where the click of the button that Enter clicks goes, once the board says which. */
internal const val SubmitClick: String = "\u0003submit\u0003"
internal const val ImageChunk: Int = 16_000
internal const val PasswordBullets: String = "•●*·"
internal val Widths: List<String> = listOf("narrow", "wide")

/** The imports of [penpotScreenBoardCode]. */
internal const val FaultFunction: String = "PenpotScreenFault"
internal const val FaultFile: String = "PenpotScreenFault.kt"

/** The imports that a sample can need for its place in the navigation. */
internal val SampleImports: List<String> =
    listOf(
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.runtime.Composable",
        "androidx.compose.ui.Modifier",
        "androidx.navigation.NavGraphBuilder",
        "androidx.navigation.NavHostController",
        "androidx.navigation.compose.composable",
    )

internal val ReferenceImports: List<String> =
    listOf(
        "androidx.compose.foundation.background",
        "androidx.compose.foundation.layout.Box",
        "androidx.compose.foundation.layout.fillMaxSize",
        "androidx.compose.foundation.layout.fillMaxWidth",
        "androidx.compose.foundation.layout.height",
        "androidx.compose.foundation.layout.padding",
        "androidx.compose.foundation.layout.requiredWidth",
        "androidx.compose.foundation.layout.wrapContentWidth",
        "androidx.compose.runtime.CompositionLocalProvider",
        "androidx.compose.ui.Alignment",
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.platform.LocalDensity",
        "androidx.compose.ui.unit.Density",
        "androidx.compose.ui.unit.dp",
    )

/**
 * The board of a sample as its reference image has it, and the composable that draws a sample as
 * that image, for a screenshot test that compares them.
 */
internal fun penpotScreenBoardCode(
    theme: String,
    hasPanels: Boolean,
    hasGlow: Boolean = false,
): String =
    """
    /**
     * A board of a screen as its reference image: [width] × [height] pixels
     * at [scale], with the system bars that it draws, [statusBar] and [navigationBar] high, covered
     * with [PenpotScreenMask].
     */
    internal class PenpotScreenBoard(
        val width: Int,
        val height: Int,
        val scale: Float,
        val statusBar: Int,
        val navigationBar: Int,
        /**
         * The file of the reference image in the references directory, as
         * `narrow/HomeScreen.png`: its own per width, for the comparisons too.
         */
        val reference: String,
        /**
         * If it is the ${if (hasPanels) "dialog or the panel" else "dialog"} of an overlay, which opens over a wide window although the board
         * is only the ${if (hasPanels) "dialog or the panel" else "dialog"}.
         */
        val dialog: Boolean = false,
        /**
         * Which of its text fields, from 0, is drawn with the focus, null without one: a
         * screenshot test gives it the focus before its picture.
         */
        val focusedField: Int? = null,
        /** If the design draws the cursor of that field, as the one of a code. */
        val drawsCursor: Boolean = false,
        /** The color of the glow of its picture in the design, if it isn't the one of its component. */
        val glow: Color = Color.Unspecified,
    )

    /** The color that covers the system bars in the references and in [PenpotScreenReference]. */
    internal val PenpotScreenMask: Color = Color(0x${"%08X".format(PenpotScreenReferences.MaskColor)})

    /**
     * Draws [content] as the reference of [board], in a window of its size in pixels: at its scale,
     * with its system bars as insets that [PenpotScreenMask] covers, as in the reference.
     */
    @Composable
    internal fun PenpotScreenReference(
        board: PenpotScreenBoard,
        content: @Composable (Modifier) -> Unit,
    ) {
        CompositionLocalProvider(LocalDensity provides Density(board.scale)${if (hasGlow) ", ${PenpotPictureGlow.designLocal(theme.removeSuffix("Theme"))} provides board.glow" else ""}) {
            Box(modifier = Modifier.fillMaxSize()) {
                content(
                    Modifier.fillMaxSize()
                        .padding(top = board.statusBar.dp, bottom = board.navigationBar.dp)
                        .then(if (board.dialog) DialogWindow else Modifier)
                )
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(board.statusBar.dp)
                            .background(PenpotScreenMask)
                )
                Box(
                    modifier =
                        Modifier.align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(board.navigationBar.dp)
                            .background(PenpotScreenMask)
                )
            }
        }
    }

    /**
     * The window of a dialog: a wide one, so the overlay draws its dialog, which the board
     * of the reference shows from its start.
     */
    private val DialogWindow: Modifier
        @Composable
        get() =
            Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true)
                .requiredWidth($theme.breakpoint.wide)
    """
        .trimIndent()
        .let { "$it\n\n" }

/**
 * The click of a link of the samples: it runs its action at once, ignores the clicks until it ends,
 * and goes on if it returns true. It stops if the screen leaves.
 */
internal val PenpotLinkFunction: String =
    """

    /**
     * The click of a link of the design: it runs [action], ignoring the clicks until it ends, and
     * calls [go] if it returns true. A screen that leaves cancels it, so it doesn't go anywhere.
     */
    @Composable
    internal fun rememberPenpotLink(action: suspend () -> Boolean, go: () -> Unit): () -> Unit {
        val scope: CoroutineScope = rememberCoroutineScope()
        val currentAction: State<suspend () -> Boolean> = rememberUpdatedState(action)
        val currentGo: State<() -> Unit> = rememberUpdatedState(go)
        val running: MutableState<Boolean> = remember { mutableStateOf(false) }
        return remember(scope) {
            {
                if (!running.value) {
                    running.value = true
                    // At once: an action that doesn't suspend goes in the same click
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            if (currentAction.value()) currentGo.value()
                        } finally {
                            running.value = false
                        }
                    }
                }
            }
        }
    }
    """
        .trimIndent()
        .let { "\n$it\n" }
