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
            (if (hasOverlays) Imports + OverlayImports else Imports).distinct()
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
            append(Links.replace("%REPLACES%", replaces))
            if (hasOverlays) {
                append(
                    Overlays.replace("%THEME%", theme)
                        .replace("%ANCHOR%", clicks?.let { "${it}ClickAnchor.bounds" } ?: "null")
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

    private val OverlayImports: List<String> =
        listOf(
            "androidx.compose.animation.core.Animatable",
            "androidx.compose.animation.core.AnimationVector1D",
            "androidx.compose.animation.core.animateFloatAsState",
            "androidx.compose.foundation.gestures.detectTapGestures",
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.layout.fillMaxSize",
            "androidx.compose.foundation.layout.padding",
            "androidx.compose.foundation.rememberScrollState",
            "androidx.compose.foundation.verticalScroll",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.LaunchedEffect",
            "androidx.compose.runtime.SideEffect",
            "androidx.compose.runtime.State",
            "androidx.compose.runtime.collectAsState",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.key",
            "androidx.compose.runtime.mutableStateListOf",
            "androidx.compose.runtime.mutableStateOf",
            "androidx.compose.runtime.remember",
            "androidx.compose.runtime.saveable.SaveableStateHolder",
            "androidx.compose.runtime.saveable.rememberSaveableStateHolder",
            "androidx.compose.runtime.setValue",
            "androidx.compose.runtime.snapshots.SnapshotStateList",
            "androidx.compose.ui.Alignment",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.drawBehind",
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.geometry.Rect",
            "androidx.compose.ui.graphics.BlendMode",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.CompositingStrategy",
            "androidx.compose.ui.graphics.graphicsLayer",
            "androidx.compose.ui.input.pointer.pointerInput",
            "androidx.compose.ui.layout.Placeable",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.platform.LocalDensity",
            "androidx.compose.ui.platform.LocalLayoutDirection",
            "androidx.compose.ui.platform.LocalWindowInfo",
            "androidx.compose.ui.semantics.dismiss",
            "androidx.compose.ui.semantics.semantics",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.IntOffset",
            "androidx.compose.ui.unit.IntRect",
            "androidx.compose.ui.unit.IntSize",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.dp",
            "androidx.compose.ui.window.Popup",
            "androidx.compose.ui.window.PopupPositionProvider",
            "androidx.compose.ui.window.PopupProperties",
            "androidx.navigation.FloatingWindow",
            "androidx.navigation.NavBackStackEntry",
            "androidx.navigation.NavDestinationBuilder",
            "androidx.navigation.NavGraphBuilder",
            "androidx.navigation.NavOptions",
            "androidx.navigation.Navigator",
            "androidx.navigation.compose.LocalOwnersProvider",
            "androidx.navigation.get",
            "kotlin.math.roundToInt",
            "kotlinx.coroutines.flow.StateFlow",
        )

    private val Links: String =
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
        |%REPLACES%
        |    currentBackStackEntry?.takeIf { it.destination.route == to }?.penpotLevel = level
        |}
        |
        |/** A link of the design of the screen or the overlay [from] that goes back or closes it. */
        |public fun NavController.penpotBack(from: String) {
        |    if (currentDestination?.route == from) popBackStack()
        |}
        |"""
            .trimMargin()

    private val Overlays: String =
        """
        |
        |/** Where an overlay opens over the window. */
        |public enum class PenpotOverlayPlacement(internal val alignment: Alignment) {
        |    /** A dialog, in the center of the window. */
        |    Dialog(Alignment.Center),
        |
        |    /** A sheet, at the bottom of the window. */
        |    Sheet(Alignment.BottomCenter),
        |
        |    /** A drawer, at the start of the window. */
        |    Drawer(Alignment.CenterStart),
        |
        |    /** A panel, at the end of the window, or as big as it if it is narrow. */
        |    Panel(Alignment.CenterEnd),
        |
        |    /** A menu, next to the layer that opens it, or in the center if nothing was clicked. */
        |    Menu(Alignment.Center);
        |
        |    /** It fades in its place. The other ones move from a side of the window. */
        |    internal val isFade: Boolean
        |        get() = this == Dialog || this == Menu
        |}
        |
        |/**
        | * The overlays of a navigation, which [PenpotScreenOverlays] draws over its `NavHost`: each one is
        | * open while its entry is in the back stack.
        | */
        |@Navigator.Name("penpot-overlay")
        |public class PenpotScreenOverlayNavigator :
        |    Navigator<PenpotScreenOverlayNavigator.Overlay>("penpot-overlay") {
        |
        |    internal val entries: StateFlow<List<NavBackStackEntry>>
        |        get() = state.backStack
        |
        |    internal val leaving: StateFlow<Set<NavBackStackEntry>>
        |        get() = state.transitionsInProgress
        |
        |    /** The window is wide, so the overlays open where the wide screens have them. */
        |    internal var isWide: Boolean by mutableStateOf(false)
        |
        |    internal fun placement(entry: NavBackStackEntry): PenpotOverlayPlacement =
        |        placement(entry.destination as Overlay)
        |
        |    private fun placement(overlay: Overlay): PenpotOverlayPlacement =
        |        if (isWide) overlay.wide else overlay.narrow
        |
        |    /** [to] opens where [from] is, so it takes its place. A menu closes when it is used. */
        |    internal fun isStep(from: NavDestination, to: NavDestination?): Boolean =
        |        from is Overlay &&
        |            to is Overlay &&
        |            (placement(from) == PenpotOverlayPlacement.Menu || placement(from) == placement(to))
        |
        |    /** Closes [entry], if it is the last one. */
        |    internal fun close(entry: NavBackStackEntry?) {
        |        if (entry != null && entry == state.backStack.value.lastOrNull()) popBackStack(entry, false)
        |    }
        |
        |    internal fun onGone(entry: NavBackStackEntry) {
        |        state.markTransitionComplete(entry)
        |    }
        |
        |    override fun createDestination(): Overlay =
        |        Overlay(this, PenpotOverlayPlacement.Sheet, PenpotOverlayPlacement.Dialog) {}
        |
        |    override fun navigate(
        |        entries: List<NavBackStackEntry>,
        |        navOptions: NavOptions?,
        |        navigatorExtras: Extras?,
        |    ) {
        |        entries.forEach(state::push)
        |    }
        |
        |    override fun popBackStack(popUpTo: NavBackStackEntry, savedState: Boolean) {
        |        state.popWithTransition(popUpTo, savedState)
        |        // The one under it is already drawn, so only what closes is still moving
        |        val moving: List<NavBackStackEntry> = state.transitionsInProgress.value.toList()
        |        moving.drop(moving.indexOf(popUpTo) + 1).forEach(state::markTransitionComplete)
        |    }
        |
        |    /** An overlay, at [narrow] where the screens are narrow and at [wide] where they are wide. */
        |    public class Overlay(
        |        navigator: PenpotScreenOverlayNavigator,
        |        internal val narrow: PenpotOverlayPlacement,
        |        internal val wide: PenpotOverlayPlacement,
        |        internal val content: @Composable (NavBackStackEntry) -> Unit,
        |    ) : NavDestination(navigator), FloatingWindow
        |}
        |
        |/**
        | * The navigator of the overlays of this navigation. Remember it before its `NavHost`, whose graph
        | * needs it.
        | */
        |public fun NavController.penpotScreenOverlays(): PenpotScreenOverlayNavigator =
        |    try {
        |        navigatorProvider[PenpotScreenOverlayNavigator::class]
        |    } catch (_: IllegalStateException) {
        |        // The provider has no other way to say that it doesn't have it yet
        |        PenpotScreenOverlayNavigator().also { navigatorProvider.addNavigator(it) }
        |    }
        |
        |/**
        | * Adds an overlay to the navigation, with the screen under it still drawn: at [narrow] where the
        | * screens are narrow and at [wide] where they are wide.
        | */
        |public fun NavGraphBuilder.penpotOverlay(
        |    route: String,
        |    narrow: PenpotOverlayPlacement,
        |    wide: PenpotOverlayPlacement,
        |    content: @Composable (NavBackStackEntry) -> Unit,
        |) {
        |    val overlays: PenpotScreenOverlayNavigator = provider[PenpotScreenOverlayNavigator::class]
        |    destination(PenpotOverlayBuilder(overlays, route, narrow, wide, content))
        |}
        |
        |private class PenpotOverlayBuilder(
        |    private val overlays: PenpotScreenOverlayNavigator,
        |    route: String,
        |    private val narrow: PenpotOverlayPlacement,
        |    private val wide: PenpotOverlayPlacement,
        |    private val content: @Composable (NavBackStackEntry) -> Unit,
        |) : NavDestinationBuilder<PenpotScreenOverlayNavigator.Overlay>(overlays, route) {
        |    override fun instantiateDestination(): PenpotScreenOverlayNavigator.Overlay =
        |        PenpotScreenOverlayNavigator.Overlay(overlays, narrow, wide, content)
        |}
        |
        |/**
        | * An overlay that is drawn: open, or on its way out.
        | *
        | * @param anchor where the layer that opened it is in the window, for a menu.
        | */
        |private class PenpotShownOverlay(
        |    val entry: NavBackStackEntry,
        |    val isStep: Boolean,
        |    val anchor: Rect?,
        |) {
        |    var isOpen: Boolean by mutableStateOf(true)
        |
        |    /** It leaves because another one takes its place. */
        |    var isReplaced: Boolean by mutableStateOf(false)
        |}
        |
        |/**
        | * The open overlays of [overlays], over all the window: a dialog fades, a sheet comes up and a
        | * drawer or a panel comes in from its side, and they close the same way back. There is one [scrim]
        | * behind them, and a click on it, Escape or the back of the device close the last one. The next
        | * step of an overlay changes in its place. Call it after the `NavHost`.
        | *
        | * A menu has no [scrim], and opens [menuGap] under what opens it, with the same start, or over it if
        | * it doesn't fit there, at [menuMargin] or more of the edges of the window.
        | */
        |@Composable
        |public fun PenpotScreenOverlays(
        |    overlays: PenpotScreenOverlayNavigator,
        |    scrim: Color = Color.Black.copy(alpha = 0.6f),
        |    menuGap: Dp = 4.dp,
        |    menuMargin: Dp = 8.dp,
        |) {
        |    val entries: List<NavBackStackEntry> by overlays.entries.collectAsState()
        |    val leaving: Set<NavBackStackEntry> by overlays.leaving.collectAsState()
        |    val shown: SnapshotStateList<PenpotShownOverlay> = remember(overlays) { mutableStateListOf() }
        |    val holder: SaveableStateHolder = rememberSaveableStateHolder()
        |    val width: Dp =
        |        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
        |    val isWide: Boolean = width >= %THEME%.breakpoint.wide
        |    // One in each place, the last one
        |    val open: List<NavBackStackEntry> =
        |        entries.filterIndexed { index, entry ->
        |            entries.drop(index + 1).none { overlays.placement(it) == overlays.placement(entry) }
        |        }
        |    SideEffect {
        |        overlays.isWide = isWide
        |        fun inPlaceOf(entry: NavBackStackEntry): (NavBackStackEntry) -> Boolean = {
        |            it != entry && overlays.placement(it) == overlays.placement(entry)
        |        }
        |        val steps: List<PenpotShownOverlay> = shown.filter { it.isOpen }
        |        shown.forEach {
        |            it.isOpen = it.entry in open
        |            it.isReplaced = !it.isOpen && open.any(inPlaceOf(it.entry))
        |        }
        |        for (entry in open) {
        |            if (shown.any { it.entry == entry }) continue
        |            val before: PenpotShownOverlay? = steps.lastOrNull { inPlaceOf(entry)(it.entry) }
        |            shown +=
        |                PenpotShownOverlay(
        |                    entry = entry,
        |                    isStep = before != null,
        |                    anchor = if (before == null) %ANCHOR% else before.anchor,
        |                )
        |        }
        |    }
        |    // One that closes before it is drawn has nothing to wait for
        |    LaunchedEffect(leaving, entries) {
        |        leaving.filter { it !in entries && shown.none { overlay -> overlay.entry == it } }
        |            .forEach(overlays::onGone)
        |    }
        |    fun isMenu(entry: NavBackStackEntry): Boolean =
        |        overlays.placement(entry) == PenpotOverlayPlacement.Menu
        |    val isDark: Boolean = open.any { !isMenu(it) }
        |    val dark: Animatable<Float, AnimationVector1D> = remember(overlays) { Animatable(0f) }
        |    LaunchedEffect(overlays, isDark) {
        |        val isDialog: Boolean =
        |            shown.lastOrNull { !isMenu(it.entry) }?.let { overlays.placement(it.entry) } ==
        |                PenpotOverlayPlacement.Dialog
        |        val duration: Int =
        |            if (!isDark && isDialog) PenpotScreenMotion.FadeOut else PenpotScreenMotion.FadeIn
        |        dark.animateTo(
        |            targetValue = if (isDark) 1f else 0f,
        |            animationSpec = tween(durationMillis = duration, easing = PenpotScreenMotion.Easing),
        |        )
        |    }
        |    if (shown.isEmpty()) return
        |    Popup(
        |        popupPositionProvider = PenpotWindowPosition,
        |        onDismissRequest = { overlays.close(overlays.entries.value.lastOrNull()) },
        |        properties =
        |            PopupProperties(
        |                focusable = open.isNotEmpty(),
        |                dismissOnClickOutside = false,
        |                clippingEnabled = false,
        |            ),
        |    ) {
        |        Box(modifier = Modifier.fillMaxSize().drawBehind { drawRect(scrim, alpha = dark.value) }) {
        |            shown.forEach { overlay ->
        |                key(overlay.entry.id) {
        |                    PenpotOverlay(
        |                        overlay = overlay,
        |                        placement = overlays.placement(overlay.entry),
        |                        scrim = scrim,
        |                        isCovered =
        |                            overlay.isOpen &&
        |                                open.drop(open.indexOf(overlay.entry) + 1).any { !isMenu(it) },
        |                        menuGap = menuGap,
        |                        menuMargin = menuMargin,
        |                        holder = holder,
        |                        onClose = { overlays.close(overlay.entry) },
        |                        onGone = {
        |                            shown.remove(overlay)
        |                            overlays.onGone(overlay.entry)
        |                        },
        |                    )
        |                }
        |            }
        |        }
        |    }
        |}
        |
        |/** One of the overlays in its [placement], with its way in and out. */
        |@Composable
        |private fun PenpotOverlay(
        |    overlay: PenpotShownOverlay,
        |    placement: PenpotOverlayPlacement,
        |    scrim: Color,
        |    isCovered: Boolean,
        |    menuGap: Dp,
        |    menuMargin: Dp,
        |    holder: SaveableStateHolder,
        |    onClose: () -> Unit,
        |    onGone: () -> Unit,
        |) {
        |    val isMenu: Boolean = placement == PenpotOverlayPlacement.Menu
        |    // What fades is at its place, and what comes from a side isn't transparent
        |    val fade: Animatable<Float, AnimationVector1D> = remember {
        |        Animatable(if (overlay.isStep || placement.isFade) 0f else 1f)
        |    }
        |    val move: Animatable<Float, AnimationVector1D> = remember {
        |        Animatable(if (overlay.isStep || placement.isFade) 1f else 0f)
        |    }
        |    LaunchedEffect(overlay.isOpen) {
        |        val isFade: Boolean =
        |            placement.isFade || if (overlay.isOpen) overlay.isStep else overlay.isReplaced
        |        val duration: Int =
        |            when {
        |                !isFade -> PenpotScreenMotion.Move
        |                overlay.isOpen -> PenpotScreenMotion.FadeIn
        |                else -> PenpotScreenMotion.FadeOut
        |            }
        |        // The step that leaves stays under the next one until that one is seen whole
        |        val delay: Int =
        |            if (!overlay.isOpen && overlay.isReplaced) PenpotScreenMotion.FadeIn else 0
        |        (if (isFade) fade else move).animateTo(
        |            targetValue = if (overlay.isOpen) 1f else 0f,
        |            animationSpec =
        |                tween(
        |                    durationMillis = duration,
        |                    delayMillis = delay,
        |                    easing = PenpotScreenMotion.Easing,
        |                ),
        |        )
        |        if (!overlay.isOpen) onGone()
        |    }
        |    val covered: State<Float> =
        |        animateFloatAsState(
        |            targetValue = if (isCovered) 1f else 0f,
        |            animationSpec =
        |                tween(
        |                    durationMillis = PenpotScreenMotion.FadeIn,
        |                    easing = PenpotScreenMotion.Easing,
        |                ),
        |        )
        |    val isRtl: Boolean = LocalLayoutDirection.current == LayoutDirection.Rtl
        |    Box(
        |        modifier =
        |            Modifier.fillMaxSize()
        |                .then(
        |                    if (!overlay.isOpen) Modifier
        |                    else Modifier.pointerInput(overlay) { detectTapGestures { onClose() } }
        |                )
        |    ) {
        |        Box(
        |            modifier =
        |                Modifier.then(
        |                        if (isMenu && overlay.anchor != null)
        |                            Modifier.penpotMenuPlace(overlay.anchor, menuGap, menuMargin)
        |                        else Modifier.align(placement.alignment)
        |                    )
        |                    .graphicsLayer {
        |                        val rest: Float = 1f - move.value
        |                        val side: Float = if (isRtl) -rest else rest
        |                        when (placement) {
        |                            PenpotOverlayPlacement.Dialog,
        |                            PenpotOverlayPlacement.Menu -> Unit
        |                            PenpotOverlayPlacement.Sheet -> translationY = size.height * rest
        |                            PenpotOverlayPlacement.Drawer -> translationX = -size.width * side
        |                            PenpotOverlayPlacement.Panel -> translationX = size.width * side
        |                        }
        |                        alpha = fade.value
        |                        if (covered.value > 0f) {
        |                            compositingStrategy = CompositingStrategy.Offscreen
        |                        }
        |                    }
        |                    // Under another one it is as dark as the screen, with no second scrim
        |                    .drawWithContent {
        |                        drawContent()
        |                        if (covered.value > 0f) {
        |                            drawRect(scrim, alpha = covered.value, blendMode = BlendMode.SrcAtop)
        |                        }
        |                    }
        |                    .then(
        |                        if (isMenu)
        |                            Modifier.verticalScroll(rememberScrollState()).padding(PenpotMenuSpace)
        |                        else Modifier
        |                    )
        |                    .semantics {
        |                        dismiss {
        |                            onClose()
        |                            true
        |                        }
        |                    }
        |                    // A click on an empty place of it doesn't close it
        |                    .pointerInput(overlay) { detectTapGestures {} }
        |        ) {
        |            val destination = overlay.entry.destination as PenpotScreenOverlayNavigator.Overlay
        |            overlay.entry.LocalOwnersProvider(holder) { destination.content(overlay.entry) }
        |        }
        |    }
        |}
        |
        |/** The space around a menu for its shadow, which its fade and its scroll would cut. */
        |private val PenpotMenuSpace: Dp = 32.dp
        |
        |/**
        | * Places a menu, which has [PenpotMenuSpace] around it, [gap] under [anchor], with the same start,
        | * or over it if it doesn't fit there, and at [margin] or more of the edges of the window.
        | */
        |private fun Modifier.penpotMenuPlace(anchor: Rect, gap: Dp, margin: Dp): Modifier =
        |    layout { measurable, constraints ->
        |        val space: Int = PenpotMenuSpace.roundToPx()
        |        val edge: Int = margin.roundToPx()
        |        val width: Int = constraints.maxWidth
        |        val height: Int = constraints.maxHeight
        |        val menu: Placeable =
        |            measurable.measure(
        |                Constraints(
        |                    maxWidth = width + space * 2,
        |                    maxHeight = (height - edge * 2).coerceAtLeast(0) + space * 2,
        |                )
        |            )
        |        val size = IntSize(menu.width - space * 2, menu.height - space * 2)
        |        val left: Int = anchor.left.roundToInt()
        |        val right: Int = anchor.right.roundToInt() - size.width
        |        // With the start of what opens it, or with its end if it doesn't fit from there
        |        val x: Int =
        |            if (layoutDirection == LayoutDirection.Rtl) if (right >= edge) right else left
        |            else if (left + size.width <= width - edge) left else right
        |        val under: Int = anchor.bottom.roundToInt() + gap.roundToPx()
        |        val over: Int = anchor.top.roundToInt() - gap.roundToPx() - size.height
        |        val y: Int = if (under + size.height <= height - edge || over < edge) under else over
        |        // One as wide as the window has its own margins
        |        fun inside(position: Int, size: Int, window: Int): Int =
        |            if (size + edge * 2 > window) (window - size) / 2
        |            else position.coerceIn(edge, window - edge - size)
        |        layout(width, height) {
        |            menu.place(
        |                x = inside(x, size.width, width) - space,
        |                y = inside(y, size.height, height) - space,
        |            )
        |        }
        |    }
        |
        |/** The overlays start at the corner of the window, as they are as big as it. */
        |private object PenpotWindowPosition : PopupPositionProvider {
        |    override fun calculatePosition(
        |        anchorBounds: IntRect,
        |        windowSize: IntSize,
        |        layoutDirection: LayoutDirection,
        |        popupContentSize: IntSize,
        |    ): IntOffset = IntOffset.Zero
        |}
        |"""
            .trimMargin()
}
