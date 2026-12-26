package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

internal fun PenpotScreensGenerator.samplesFile(
    samples: List<ScreenSample>,
    hasGlow: Boolean,
): String = buildString {
    append("// Generated from the Penpot screens. Do not edit it.\n\n")
    append("package $packageName\n\n")
    val imports: MutableSet<String> = sortedSetOf()
    imports += "androidx.compose.runtime.Composable"
    imports += "androidx.compose.ui.Modifier"
    imports += "androidx.navigation.NavGraphBuilder"
    imports += "androidx.navigation.NavHostController"
    imports += "androidx.navigation.compose.NavHost"
    imports += "androidx.navigation.compose.rememberNavController"
    if (usedImages.isNotEmpty()) {
        imports += "androidx.compose.ui.graphics.painter.BitmapPainter"
        imports += "androidx.compose.ui.graphics.painter.Painter"
        imports += "kotlin.io.encoding.Base64"
        imports += "org.jetbrains.compose.resources.decodeToImageBitmap"
    }
    imports += ReferenceImports
    val hasActions: Boolean = samples.any { it.actions != null }
    if (hasActions) {
        imports += "androidx.compose.runtime.MutableState"
        imports += "androidx.compose.runtime.State"
        imports += "androidx.compose.runtime.mutableStateOf"
        imports += "androidx.compose.runtime.remember"
        imports += "androidx.compose.runtime.rememberCoroutineScope"
        imports += "androidx.compose.runtime.rememberUpdatedState"
        imports += "kotlinx.coroutines.CoroutineScope"
        imports += "kotlinx.coroutines.CoroutineStart"
        imports += "kotlinx.coroutines.launch"
    }
    val hasOverlays: Boolean = samples.any { it.isOverlay }
    val hasPanels: Boolean = samples.any { PenpotOverlayKind.Panel in it.kinds.values }
    if (hasOverlays) imports += "androidx.compose.runtime.remember"
    imports.forEach { append("import $it\n") }
    append("\n")
    append(
        "/** A generated screen with the texts of the design and callbacks that do nothing. */\n"
    )
    append("internal class PenpotScreenSample(\n")
    append("    /** The widths of the boards that it draws, as `narrow` and `wide`. */\n")
    append("    val widths: List<String>,\n")
    append(
        if (underConstruction.isEmpty())
            "    /** The boards of [widths], as the images of their references. */\n"
        else
            "    /**\n     * The boards of [widths], as the images of their references. The ones under construction\n" +
                "     * aren't here, as their images have what their screens don't draw yet.\n     */\n"
    )
    append("    val boards: Map<String, PenpotScreenBoard>,\n")
    append("    val content: @Composable (Modifier) -> Unit,\n")
    append(")\n\n")
    append(penpotScreenBoardCode(theme, hasPanels, hasGlow))
    append("/** The samples of the screens, by the name of their composable. */\n")
    append("internal val penpotScreenSamples: Map<String, PenpotScreenSample> =\n")
    append("    mapOf(\n")
    samples.forEach { sample ->
        append("        \"${sample.function}\" to ${sample.variable}Sample,\n")
    }
    append("    )\n")
    append("\n/** The routes of the screens with a sample, the names of their composables. */\n")
    append("internal object PenpotScreenRoutes {\n")
    samples.forEach { sample ->
        append("    const val ${sample.function}: String = \"${sample.function}\"\n")
    }
    append("}\n\n")
    append(
        "/**\n * The routes of the overlays, which open over another screen, so a navigation doesn't\n" +
            " * start with them.\n */\n"
    )
    append("internal val penpotScreenOverlays: Set<String> =\n")
    append(
        "    setOf(${samples.filter { it.isOverlay }.joinToString { "PenpotScreenRoutes.${it.function}" }})\n\n"
    )
    append(
        "/**\n * A link of the prototype of the design: a click on the layer with [text] of the screen\n" +
            " * [from] goes to the screen [to], or back to the previous one if it is null. Only the boards\n" +
            " * of its [widths] have it, as `narrow`: a sheet without a dialog opens from narrow screens.\n */\n"
    )
    append(
        "internal class PenpotScreenLink(\n    val from: String,\n    val text: String?,\n    val to: String?,\n    val widths: Set<String>,\n)\n\n"
    )
    append("/** The links of the prototype of the design between the samples. */\n")
    append("internal val penpotScreenLinks: List<PenpotScreenLink> =\n")
    append("    listOf<List<PenpotScreenLink>>(\n")
    samples.filter { it.hasLinks }.forEach { append("        ${it.variable}Links,\n") }
    append("    )\n        .flatten()\n\n")
    if (hasActions) {
        append("/** The actions of the links of the screens, for [PenpotScreensNavigation]. */\n")
        append("internal class PenpotScreensActions {\n")
        samples
            .filter { it.actions != null }
            .forEach {
                append(
                    "\n    /** The actions of the links of [${it.function}]. */\n" +
                        "    var ${it.variable}: ${it.function}Actions = ${it.function}Actions()\n"
                )
            }
        append("}\n\n")
    }
    append(
        "/**\n * The samples of the screens linked as the prototype of the design: a click goes to the screen\n" +
            " * that the design links, or back, and the other ones do nothing. A click that goes somewhere\n" +
            " * runs its action of the `Actions` of its screen first, and stays if it returns false.\n *\n" +
            " * @param startScreen the route of the first screen, one of [PenpotScreenRoutes].\n"
    )
    if (hasActions) append(" * @param actions the actions of the links of the screens.\n")
    append(
        " * @param screens the screens of the app, as `penpotScreen(PenpotScreenRoutes.HomeScreen) { … }`,\n" +
            " *   each one in the place of the sample of its route.\n"
    )
    append(" */\n")
    append("@Composable\n")
    append("internal fun PenpotScreensNavigation(\n")
    append("    startScreen: String,\n")
    append("    modifier: Modifier = Modifier,\n")
    append("    navController: NavHostController = rememberNavController(),\n")
    if (hasActions) {
        append("    actions: PenpotScreensActions = remember { PenpotScreensActions() },\n")
    }
    append("    screens: NavGraphBuilder.(NavHostController) -> Unit = {},\n")
    append(") {\n")
    if (hasOverlays) {
        append(
            "    val overlays: PenpotScreenOverlayNavigator =\n" +
                "        remember(navController) { navController.penpotScreenOverlays() }\n"
        )
    }
    append(
        "    NavHost(\n        navController = navController,\n" +
            "        startDestination = startScreen,\n        modifier = modifier,\n" +
            "        enterTransition = { PenpotScreenMotion.enter },\n" +
            "        exitTransition = { PenpotScreenMotion.exit },\n" +
            "        popEnterTransition = { PenpotScreenMotion.popEnter },\n" +
            "        popExitTransition = { PenpotScreenMotion.popExit },\n    ) {\n"
    )
    samples.forEach { sample ->
        val arguments: String =
            if (sample.actions == null) "navController"
            else "navController, actions.${sample.variable}"
        append("        ${sample.variable}($arguments)\n")
    }
    // The last destination of a route is the one that the graph keeps
    append("        screens(navController)\n")
    append("    }\n")
    if (hasOverlays) append("    PenpotScreenOverlays(overlays)\n")
    append("}\n")
    if (hasActions) append(PenpotLinkFunction)
    if (usedImages.isNotEmpty()) {
        append(
            "\n/** The photos that the screens show in the design, as the samples of their data. */\n"
        )
        append("internal object PenpotScreenImages {\n")
        usedImages.forEach { id ->
            val image: JsonObject = images.child(id)!!
            append("\n    /** The Penpot image `${image.string("name")}`. */\n")
            // In parts: a string of a class file has up to 65535 bytes
            val parts: String =
                image.string("data").orEmpty().chunked(ImageChunk).joinToString("") {
                    "            \"$it\",\n"
                }
            append(
                "    val ${imageName(id)}: Painter by lazy {\n        painter(\n$parts        )\n    }\n"
            )
        }
        append("\n    private fun painter(vararg base64: String): Painter =\n")
        append(
            "        BitmapPainter(image = Base64.decode(base64.joinToString(\"\")).decodeToImageBitmap())\n"
        )
        append("}\n")
    }
}

/**
 * The file of a [sample]: its content, its [links] and its place in the navigation, apart from the
 * other ones, as a class file has a limit that the samples of many screens pass.
 */
internal fun PenpotScreensGenerator.sampleFile(
    sample: ScreenSample,
    links: List<ScreenGraphLink>,
): String {
    val function: String = sample.function
    val actions: String =
        if (sample.actions == null) ""
        else "    actions: ${function}Actions = ${function}Actions(),\n"
    val code: String = buildString {
        sample.actions?.let { append("$it\n") }
        val list: String = sample.widths.joinToString { "\"$it\"" }
        val boards: String =
            sample.boards.entries.joinToString { (width, board) ->
                "\"$width\" to ${boardCode(board, referenceScales[width] ?: 1.0, sample.isPartOfWindow(width))}"
            }
        append("/** The sample of [$function]. */\n")
        append("internal val ${sample.variable}Sample: PenpotScreenSample =\n")
        append(
            "    PenpotScreenSample(listOf($list), mapOf($boards)) { ${function}Sample(it) }\n\n"
        )
        if (sample.hasLinks) {
            append("/** The links of the prototype of the design from [$function]. */\n")
            append("internal val ${sample.variable}Links: List<PenpotScreenLink> =\n")
            append("    listOf(\n")
            links.forEach { (from, text, to, widths) ->
                val widthsSet: String =
                    widths.joinToString(prefix = "setOf(", postfix = ")") { literal(it) }
                append(
                    "        PenpotScreenLink(from = PenpotScreenRoutes.$from, text = ${text?.let(::literal) ?: "null"}, to = ${to?.let { "PenpotScreenRoutes.$it" } ?: "null"}, widths = $widthsSet),\n"
                )
            }
            append("    )\n\n")
        }
        append(destination(sample, links))
        append(
            "\n@Composable\nprivate fun ${function}Sample(\n    modifier: Modifier,\n    navigate: (String) -> Unit = {},\n    back: () -> Unit = {},\n$actions) {\n"
        )
        append(sample.body)
        append("}\n")
    }
    val names: Set<String> =
        Regex("""[\p{L}_][\p{L}\p{Nd}_]*""").findAll(code).map { it.value }.toSet()
    val imports: Set<String> =
        (sampleImports + sample.imports + SampleImports)
            .filter { it.substringAfterLast(".") in names }
            .toSortedSet()
    return buildString {
        append("// Generated from the Penpot screens. Do not edit it.\n\n")
        append("package $packageName\n\n")
        imports.forEach { append("import $it\n") }
        append("\n")
        append(code)
    }
}

/** The place of a [sample] in the navigation, a dialog if it is an overlay. */
internal fun PenpotScreensGenerator.destination(
    sample: ScreenSample,
    links: List<ScreenGraphLink>,
): String = buildString {
    val function: String = sample.function
    append("/** [$function] in the navigation of the samples. */\n")
    append("internal fun NavGraphBuilder.${sample.variable}(\n")
    append("    navController: NavHostController,\n")
    if (sample.actions != null) append("    actions: ${function}Actions,\n")
    append(") {\n")
    if (sample.isOverlay) {
        // An overlay opens over the screen under it, which stays drawn
        val narrow: PenpotOverlayKind = sample.kinds["narrow"] ?: sample.kinds.getValue("wide")
        val wide: PenpotOverlayKind = sample.kinds["wide"] ?: narrow
        append(
            "    penpotOverlay(\n        route = PenpotScreenRoutes.$function,\n" +
                "        narrow = PenpotOverlayPlacement.${narrow.name},\n" +
                "        wide = PenpotOverlayPlacement.${wide.name},\n" +
                "    ) {\n"
        )
    } else {
        append("    penpotScreen(route = PenpotScreenRoutes.$function) {\n")
    }
    val route = "PenpotScreenRoutes.$function"
    val details: List<String> =
        links.mapNotNull { it.to }.filter { it in sample.details }.distinct().sorted()
    append("        ${function}Sample(\n")
    append("            modifier = Modifier,\n")
    if (details.isEmpty()) {
        append("            navigate = { navController.penpotNavigate(from = $route, to = it) },\n")
    } else {
        append("            navigate = {\n")
        append("                val details: Set<String> =\n                    setOf(\n")
        details.forEach { append("                        PenpotScreenRoutes.$it,\n") }
        append("                    )\n")
        append(
            "                navController.penpotNavigate(from = $route, to = it, isDetail = it in details)\n"
        )
        append("            },\n")
    }
    append("            back = { navController.penpotBack(from = $route) },\n")
    if (sample.actions != null) append("            actions = actions,\n")
    append("        )\n")
    append("    }\n")
    append("}\n")
}
