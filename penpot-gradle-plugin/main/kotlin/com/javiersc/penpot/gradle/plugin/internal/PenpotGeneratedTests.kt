package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What is tested. */
internal data class PenpotTestKinds(
    val components: Boolean,
    val assets: Boolean,
    val screens: Boolean,
    val tokens: Boolean = false,
)

/** A picture of Penpot that a test compares with: of a state of a component, or of a board. */
internal data class PenpotTestPicture(
    /** Its file, from the directory of the pictures. */
    val path: String,
    /** The component, as `Inputs / tag`, or the screen, as `Settings - Profile`. */
    val name: String,
    /** The values of the variant of the component. */
    val properties: Map<String, String> = emptyMap(),
    /** The width of the board of a screen, null for a component. */
    val width: String? = null,
    val scale: Double,
    /** What is around it, in units of the design: a screen is only its board. */
    val margin: Int = 0,
    val theme: PenpotTestTheme = PenpotTestTheme(),
    /** What tells the state from the other ones of the component, as `size lg`. */
    val label: String = width.orEmpty(),
    /** The name of its test, the one of its component or its screen. */
    val test: String = "",
    /** The composable that draws it, as the samples name it. */
    val sample: String = "",
    /** The heights of the system bars of a board, at its top and at its bottom. */
    val bars: Pair<Int, Int> = 0 to 0,
    /** The board to paint, for a token, which is in no file of Penpot. */
    val board: JsonObject? = null,
    /** The size of the picture of a screen, in pixels: the one of the board that the app draws. */
    val pixels: Pair<Int, Int>? = null,
) {
    fun json(): JsonObject =
        JsonObject(
            buildMap {
                put("path", JsonPrimitive(path))
                put(if (width == null) "component" else "screen", JsonPrimitive(name))
                put("properties", JsonObject(properties.mapValues { JsonPrimitive(it.value) }))
                put("width", JsonPrimitive(width))
                put("scale", JsonPrimitive(scale))
                put("margin", JsonPrimitive(margin))
                put("label", JsonPrimitive(label))
                put("test", JsonPrimitive(test))
                put("sample", JsonPrimitive(sample))
                theme.name?.let { put("theme", JsonPrimitive(it)) }
                put("statusBar", JsonPrimitive(bars.first))
                put("navigationBar", JsonPrimitive(bars.second))
                if (board != null) put("board", board)
                pixels?.let { (w, h) ->
                    put("pixels", JsonArray(listOf(JsonPrimitive(w), JsonPrimitive(h))))
                }
                putAll(theme.json())
            }
        )
}

/** The tests of a design. */
internal data class PenpotGeneratedTests(
    /** The Kotlin files, by their path from the root of the sources. */
    val files: Map<String, String>,
    /** The pictures of Penpot that they compare with, from the directory of the pictures. */
    val pictures: List<PenpotTestPicture>,
    /** What has no test, with why. */
    val missing: List<String>,
    /** What has no test because it needs none, with why. */
    val skipped: List<String> = emptyList(),
) {

    companion object {

        fun of(
            design: PenpotDesign,
            /** The components of the design. */
            components: String,
            /** The screens as the generation draws them, null without screens. */
            screens: String?,
            /** The photos of the components, by Penpot id. */
            photos: Map<String, JsonElement>,
            kinds: PenpotTestKinds,
            /** The scales of the boards of the screens by width. */
            screenScales: Map<String, Double>,
            /** The Penpot groups of the icons and the images, which are the assets. */
            drawingGroups: Set<String>,
            scale: Double,
            code: PenpotTestCode,
            themes: List<PenpotTestTheme> = listOf(PenpotTestTheme()),
            tokens: PenpotTestTokens? = null,
        ): PenpotGeneratedTests {
            val files: MutableMap<String, String> = sortedMapOf()
            val pictures: MutableList<PenpotTestPicture> = mutableListOf()
            val missing: MutableList<String> = mutableListOf()
            val skipped: MutableList<String> = mutableListOf()
            val drawnKinds: MutableSet<String> = mutableSetOf()
            val generated: PenpotGeneratedComponents = design.components()

            fun write(packageName: String, sources: Map<String, String>) {
                sources.forEach { (name, content) ->
                    files["${packageName.replace(".", "/")}/$name"] = content
                }
            }

            fun compare(
                kind: String,
                states: List<PenpotTestState>,
                boards: String,
                picture: (PenpotTestState) -> JsonObject? = { null },
            ) {
                val drawn: PenpotGeneratedScreens =
                    design.screens(
                        screens = boards,
                        components = generated,
                        stringResources = null,
                        referenceScales = mapOf("wide" to scale),
                    )
                write(code.packageOf(kind), code.samples(drawn.files, kind))
                val faults: Map<String, List<String>> =
                    drawn.violations.groupBy({ it.screen.substringBefore(" [") }, { it.message })
                // A state with a fault is drawn with a crossed box, which there is nothing to
                // compare with: it has no test, and the report says why
                val samples: Set<String> =
                    drawn.files.keys
                        .filter { it.endsWith("Sample.kt") }
                        .map { it.removeSuffix("Sample.kt") }
                        .toSet() - faults.keys.map(PenpotScreenReferences::function).toSet()
                write(code.packageOf(kind), mapOf(code.cases(kind)))
                drawnKinds += kind
                states.forEach { state ->
                    if (PenpotScreenReferences.function(state.screen) in samples) {
                        themes.forEach { theme ->
                            pictures +=
                                PenpotTestPicture(
                                    path = "$kind/${theme.picture(state.picture)}",
                                    name = state.component,
                                    properties = state.properties,
                                    scale = scale,
                                    margin = PenpotTestCode.Margin,
                                    theme = theme,
                                    label = state.label,
                                    test = code.testOf(kind, state.component),
                                    sample = PenpotScreenReferences.function(state.screen),
                                    board = picture(state),
                                )
                        }
                    } else {
                        val lacks: List<String> =
                            drawn.lacks
                                .filter { "${state.screen} [" in it }
                                .map { it.replace("${state.screen} [wide]: ", "") }
                        val fault: String? = faults[state.screen]?.distinct()?.joinToString("; ")
                        // Penpot only has a drawing of what the project writes by hand
                        val isHandWritten: Boolean =
                            fault == null &&
                                lacks.isNotEmpty() &&
                                lacks.all { it.endsWith(PenpotGeneratedScreens.HandWritten) }
                        val why: String =
                            fault
                                ?: lacks.joinToString("; ").ifEmpty { null }
                                // What the design lacks for every screen, as a token
                                ?: faults[PenpotScreenViolation.Everywhere]?.joinToString("; ")
                                ?: "it has no sample"
                        (if (isHandWritten) skipped else missing) +=
                            "`${state.component}` (${state.label}): $why"
                    }
                }
            }

            fun states(kind: String, names: Set<String>, reduce: Boolean) {
                val all: List<PenpotTestState> = PenpotTestStates.of(components, names)
                val scaled: Set<PenpotTestState> =
                    PenpotTestStates.scaled(components, all, design.customMarks)
                scaled.forEach {
                    skipped +=
                        "`${it.component}` (${it.label}): it is only a smaller drawing, as its " +
                            "`responsive` says"
                }
                val states: List<PenpotTestState> =
                    (all - scaled).let { if (reduce) PenpotTestStates.eachValue(it) else it }
                if (states.isEmpty()) return
                val boards: String =
                    PenpotTestStates.screens(components, states, photos, drawings = reduce)
                compare(kind, states, boards)
            }

            if (kinds.tokens && tokens != null) {
                val boards: Map<PenpotTestState, PenpotTokenBoard> =
                    tokens.boards().associateBy { it.state }
                compare(
                    kind = PenpotTestCode.Tokens,
                    states = boards.keys.toList(),
                    boards = PenpotTestTokens.screens(boards.values),
                    picture = { boards.getValue(it).picture },
                )
            }
            if (kinds.components) {
                states(PenpotTestCode.Components, generated.apis.keys, reduce = false)
                generated.violations
                    .map { it.component }
                    .distinct()
                    .forEach {
                        missing += "`$it`: it isn't generated, as it breaks a rule"
                    }
            }
            if (kinds.assets) {
                val names: Set<String> =
                    PenpotTestStates.names(components)
                        .filter { it.substringBefore("/").trim() in drawingGroups }
                        .toSet()
                states(PenpotTestCode.Assets, names, reduce = true)
            }
            if (kinds.screens && screens != null) {
                val drawn: PenpotGeneratedScreens =
                    design.screens(screens, design.components(true), stringResources = null)
                val names: Map<String, String> =
                    drawn.generated.keys.associateBy(PenpotOverlayKind::function)
                val boards: Map<String, List<String>> =
                    drawn.generated
                        .mapKeys { PenpotOverlayKind.function(it.key) }
                        .filterKeys { "${it}Sample.kt" in drawn.files }
                if (boards.isNotEmpty()) {
                    write(
                        code.packageOf(PenpotTestCode.Screens),
                        mapOf(code.cases(PenpotTestCode.Screens)),
                    )
                    drawnKinds += PenpotTestCode.Screens
                }
                val sizes: Map<Pair<String, String>, PenpotScreenBoard> =
                    PenpotScreenReferences.boards(screens).associateBy { it.function to it.width }
                boards.forEach { (function, widths) ->
                    for (width in widths) for (theme in themes) {
                        val path: String = PenpotScreenReferences.path(width, function)
                        pictures +=
                            PenpotTestPicture(
                                path = "${PenpotTestCode.Screens}/${theme.picture(path)}",
                                name = names.getValue(function),
                                width = width,
                                scale = screenScales[width] ?: 1.0,
                                theme = theme,
                                test = "${code.packageOf(PenpotTestCode.Screens)}.${function}Test",
                                sample = function,
                                bars =
                                    sizes[function to width]?.let {
                                        it.statusBar to it.navigationBar
                                    } ?: (0 to 0),
                                pixels =
                                    sizes[function to width]?.pixels(screenScales[width] ?: 1.0),
                            )
                    }
                }
                drawn.generated.keys
                    .filter { PenpotOverlayKind.function(it) !in boards }
                    .forEach { missing += "`$it`: its screen has no sample" }
            }
            if (files.isNotEmpty()) {
                write(code.packageOf("").removeSuffix("."), mapOf(code.support(drawnKinds)))
            }
            pictures
                .groupBy { it.path }
                .filterValues { it.size > 1 }
                .keys
                .forEach {
                    penpotFail(
                        "Two states have the same picture, `$it`: rename the value of a variant"
                    )
                }
            return PenpotGeneratedTests(files, pictures, missing, skipped)
        }
    }
}
