package com.javiersc.penpot.gradle.plugin.internal

/**
 * The generated file of how the screens and the overlays move: their durations, the links between
 * them and the place of the overlays over the window. The samples use it, and an app can use it in
 * its own `NavHost`, with other times.
 */
internal object PenpotScreenNavigationCode {

    const val FileName: String = "PenpotScreenMotion.kt"

    /** The modifier of a part of a screen: see [PenpotScreenParts]. */
    const val PartFunction: String = "penpotScreenPart"

    /**
     * The file, with the overlays if the design [hasOverlays]. The names of the effects of the
     * clicks, which say what opens a menu, start with [clicks], null if nothing is clicked.
     */
    fun file(packageName: String, theme: String, hasOverlays: Boolean, clicks: String?): String {
        val imports: List<String> =
            (if (hasOverlays) Imports + PenpotScreenOverlaysCode.Imports else Imports).distinct()
        val replaces: String =
            if (!hasOverlays) "    navigate(route = to)"
            else
                """
                |    val overlays: PenpotScreenOverlayNavigator = penpotScreenOverlays()
                |    navigate(route = to) {
                |        // The next step of an overlay takes its place, so the back stack doesn't grow
                |        if (overlays.isStep(current, graph.findNode(to))) popUpTo(from) { inclusive = true }
                |    }
                """
                    .trimMargin()
        return buildString {
            append("// Generated from the Penpot screens. Do not edit it.\n\n")
            append("package $packageName\n\n")
            imports.sorted().forEach { append("import $it\n") }
            append("\n")
            append(links(replaces))
            if (hasOverlays) {
                append(
                    PenpotScreenOverlaysCode.code(
                        theme = theme,
                        anchor = clicks?.let { "${it}ClickAnchor.bounds" } ?: "null",
                    )
                )
            }
        }
    }

    private val Imports: List<String> =
        listOf(
            "androidx.compose.animation.AnimatedContentScope",
            "androidx.compose.animation.AnimatedVisibilityScope",
            "androidx.compose.animation.EnterExitState",
            "androidx.compose.animation.EnterTransition",
            "androidx.compose.animation.ExitTransition",
            "androidx.compose.animation.core.Easing",
            "androidx.compose.animation.core.FastOutSlowInEasing",
            "androidx.compose.animation.core.animateFloat",
            "androidx.compose.animation.core.snap",
            "androidx.compose.animation.core.tween",
            "androidx.compose.animation.fadeIn",
            "androidx.compose.animation.fadeOut",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.CompositionLocalProvider",
            "androidx.compose.runtime.DisposableEffect",
            "androidx.compose.runtime.ProvidableCompositionLocal",
            "androidx.compose.runtime.State",
            "androidx.compose.runtime.remember",
            "androidx.compose.runtime.staticCompositionLocalOf",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.geometry.Rect",
            "androidx.compose.ui.graphics.Paint",
            "androidx.compose.ui.graphics.drawscope.ContentDrawScope",
            "androidx.compose.ui.graphics.drawscope.translate",
            "androidx.compose.ui.layout.LayoutCoordinates",
            "androidx.compose.ui.layout.positionInWindow",
            "androidx.compose.ui.node.CompositionLocalConsumerModifierNode",
            "androidx.compose.ui.node.DrawModifierNode",
            "androidx.compose.ui.node.GlobalPositionAwareModifierNode",
            "androidx.compose.ui.node.ModifierNodeElement",
            "androidx.compose.ui.node.currentValueOf",
            "androidx.compose.ui.platform.LocalWindowInfo",
            "androidx.compose.ui.platform.WindowInfo",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.dp",
            "androidx.compose.ui.unit.toSize",
            "androidx.navigation.NavBackStackEntry",
            "androidx.navigation.NavController",
            "androidx.navigation.NavDestination",
            "androidx.navigation.NavGraphBuilder",
            "androidx.navigation.compose.composable",
            "kotlin.math.abs",
        )

    /** The motion and the links, whose next step of an overlay [replaces] it. */
    private fun links(replaces: String): String =
        """
        |/**
        | * How the screens and the overlays move, the same everywhere: a `NavHost` with [enter], [exit],
        | * [popEnter] and [popExit], and its screens added with [penpotScreen], changes them as the
        | * samples do. What is equal in both screens stays still, as the menu; the rest of the one that
        | * leaves fades out, and then the rest of the one that arrives fades in, from the end side if it
        | * is a detail of the first one.
        | */
        |public object PenpotScreenMotion {
        |    /** What leaves fades out in this time, in milliseconds. */
        |    public const val FadeOut: Int = 120
        |
        |    /** What arrives fades in in this time, in milliseconds. */
        |    public const val FadeIn: Int = 220
        |
        |    /** What moves, as a sheet that comes up, takes this time, in milliseconds. */
        |    public const val Move: Int = 320
        |
        |    public val Easing: Easing = FastOutSlowInEasing
        |
        |    /** How far a detail comes from. */
        |    public val Slide: Dp = 48.dp
        |
        |    /** A screen fades in over what stays still, once the rest of the other one has gone. */
        |    public val enter: EnterTransition =
        |        fadeIn(tween(durationMillis = FadeOut, delayMillis = FadeOut, easing = Easing))
        |
        |    /** The screen that leaves stays drawn under the new one until that one is seen whole. */
        |    public val exit: ExitTransition = fadeOut(snap(delayMillis = FadeOut * 2))
        |
        |    /** Going back, the screen that arrives is already under the one that leaves. */
        |    public val popEnter: EnterTransition = EnterTransition.None
        |
        |    /** Going back, what stays still fades over the other screen, once the rest has gone. */
        |    public val popExit: ExitTransition =
        |        fadeOut(tween(durationMillis = FadeOut, delayMillis = FadeOut, easing = Easing))
        |}
        |
        |/** Adds a screen to the navigation, whose parts change as [PenpotScreenMotion] says. */
        |public fun NavGraphBuilder.penpotScreen(
        |    route: String,
        |    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
        |) {
        |    composable(route = route) { entry ->
        |        PenpotChangingScreen(level = entry.penpotLevel) { content(entry) }
        |    }
        |}
        |
        |/** How many details are open under the screen of this entry, which [penpotNavigate] writes. */
        |private var NavBackStackEntry.penpotLevel: Int
        |    get() = savedStateHandle["penpotLevel"] ?: 0
        |    set(level) {
        |        savedStateHandle["penpotLevel"] = level
        |    }
        |
        |/**
        | * The [content] of a screen in an `AnimatedContent` or a `NavHost`, whose parts fade. The one with
        | * the higher [level] of the two comes from the end side, and goes back to it.
        | */
        |@Composable
        |public fun AnimatedVisibilityScope.PenpotChangingScreen(
        |    level: Int = 0,
        |    content: @Composable () -> Unit,
        |) {
        |    val window: WindowInfo = LocalWindowInfo.current
        |    val seen: State<Float> =
        |        transition.animateFloat(
        |            transitionSpec = {
        |                if (targetState == EnterExitState.Visible)
        |                    tween(
        |                        durationMillis = PenpotScreenMotion.FadeIn,
        |                        delayMillis = PenpotScreenMotion.FadeOut,
        |                        easing = PenpotScreenMotion.Easing,
        |                    )
        |                else
        |                    tween(
        |                        durationMillis = PenpotScreenMotion.FadeOut,
        |                        easing = PenpotScreenMotion.Easing,
        |                    )
        |            },
        |            label = "parts",
        |        ) { state ->
        |            if (state == EnterExitState.Visible) 1f else 0f
        |        }
        |    val screen: PenpotShownScreen =
        |        remember(window, seen, level) { PenpotShownScreen(window, seen, level) }
        |    DisposableEffect(screen) {
        |        PenpotShownScreen.all += screen
        |        onDispose { PenpotShownScreen.all -= screen }
        |    }
        |    CompositionLocalProvider(LocalPenpotShownScreen provides screen, content = content)
        |}
        |
        |/** A screen in [window], with what is seen of its parts that change, from 0 to 1, in [seen]. */
        |private class PenpotShownScreen(
        |    val window: WindowInfo,
        |    val seen: State<Float>,
        |    val level: Int,
        |) {
        |
        |    /** The places in the window of the parts that other screens have too. */
        |    val places: MutableMap<String, Rect> = mutableMapOf()
        |
        |    /** Another screen of the window draws [part] in the same place. */
        |    fun isStill(part: String): Boolean {
        |        val place: Rect = places[part] ?: return false
        |        return others().any { it.places[part]?.isAt(place) == true }
        |    }
        |
        |    /** The side where it goes: 1 to the end, for a detail, -1 to the start, or 0 if it stays. */
        |    fun side(): Int = others().firstOrNull()?.let { level.compareTo(it.level) } ?: 0
        |
        |    private fun others(): List<PenpotShownScreen> = all.filter {
        |        it !== this && it.window === window
        |    }
        |
        |    private fun Rect.isAt(other: Rect): Boolean =
        |        abs(left - other.left) <= 1f &&
        |            abs(top - other.top) <= 1f &&
        |            abs(right - other.right) <= 1f &&
        |            abs(bottom - other.bottom) <= 1f
        |
        |    companion object {
        |        /** The screens that are drawn: the one of each window, and the other one of a change. */
        |        val all: MutableList<PenpotShownScreen> = mutableListOf()
        |    }
        |}
        |
        |private val LocalPenpotShownScreen: ProvidableCompositionLocal<PenpotShownScreen?> =
        |    staticCompositionLocalOf {
        |        null
        |    }
        |
        |/**
        | * A part of a screen: it fades when the screen changes, or stays still if the other screen has
        | * the same one, [still], in the same place.
        | */
        |internal fun Modifier.penpotScreenPart(still: String? = null): Modifier =
        |    this then PenpotScreenPartElement(still)
        |
        |private data class PenpotScreenPartElement(val still: String?) :
        |    ModifierNodeElement<PenpotScreenPartNode>() {
        |    override fun create(): PenpotScreenPartNode = PenpotScreenPartNode(still)
        |
        |    override fun update(node: PenpotScreenPartNode) {
        |        node.still = still
        |    }
        |}
        |
        |private class PenpotScreenPartNode(var still: String?) :
        |    Modifier.Node(),
        |    DrawModifierNode,
        |    GlobalPositionAwareModifierNode,
        |    CompositionLocalConsumerModifierNode {
        |
        |    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        |        val part: String = still ?: return
        |        currentValueOf(LocalPenpotShownScreen)
        |            ?.places
        |            ?.put(part, Rect(coordinates.positionInWindow(), coordinates.size.toSize()))
        |    }
        |
        |    override fun ContentDrawScope.draw() {
        |        val screen: PenpotShownScreen? = currentValueOf(LocalPenpotShownScreen)
        |        val seen: Float = screen?.seen?.value ?: 1f
        |        if (seen == 1f || still?.let { screen?.isStill(it) } == true) {
        |            drawContent()
        |            return
        |        }
        |        if (seen == 0f) return
        |        // With its shadow, which is out of it
        |        val area: Rect = Rect(0f, 0f, size.width, size.height).inflate(PartShadow.toPx())
        |        val side: Int = (screen?.side() ?: 0) * if (layoutDirection == LayoutDirection.Rtl) -1 else 1
        |        translate(left = PenpotScreenMotion.Slide.toPx() * side * (1f - seen)) {
        |            drawContext.canvas.saveLayer(area, Paint().apply { alpha = seen })
        |            this@draw.drawContent()
        |            drawContext.canvas.restore()
        |        }
        |    }
        |
        |    private companion object {
        |        val PartShadow: Dp = 32.dp
        |    }
        |}
        |
        |/**
        | * A link of the design from the screen or the overlay [from] to [to]: it goes back to [to] if it is
        | * under [from], closing what is over it, and opens it if it isn't. A click on [from] while it leaves
        | * does nothing, so two clicks open one. One that [isDetail] comes from the side, as the detail of a
        | * row, and the other ones, as a tab, only change what is different.
        | */
        |public fun NavController.penpotNavigate(from: String, to: String, isDetail: Boolean = false) {
        |    val current: NavDestination = currentDestination ?: return
        |    if (current.route != from || from == to) return
        |    if (popBackStack(route = to, inclusive = false)) return
        |    val level: Int = (currentBackStackEntry?.penpotLevel ?: 0) + if (isDetail) 1 else 0
        |$replaces
        |    currentBackStackEntry?.takeIf { it.destination.route == to }?.penpotLevel = level
        |}
        |
        |/** A link of the design of the screen or the overlay [from] that goes back or closes it. */
        |public fun NavController.penpotBack(from: String) {
        |    if (currentDestination?.route == from) popBackStack()
        |}
        |"""
            .trimMargin()
}
