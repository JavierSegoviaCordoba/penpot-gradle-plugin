package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The parts of a design. The generation and the check of the design read it here, so the rules that
 * they find broken are the same.
 */
internal class PenpotDesign(
    private val tokens: String,
    components: JsonObject,
    /**
     * The screens file, whole for the check, or as the generation draws it: see
     * [PenpotUnderConstruction.reduced]. Null without screens.
     */
    screens: JsonObject?,
    private val config: PenpotComponentsConfig,
) {

    private val calendars = PenpotCalendarSizes(components)

    /** What to say of a value without a token. */
    val hints: PenpotTokenHints = PenpotTokenHints(PenpotTokens.parse(tokens))

    /**
     * The layers of each variant of each component with values without a token. A component that is
     * written by hand isn't here: no code reads its values.
     */
    val rawValues: Map<String, Map<String, List<PenpotRawLayer>>> =
        variants(components).mapValues { (_, variants) ->
            variants.mapValues { (_, variant) -> PenpotRawValues.read(variant) }
        }

    /** The layers of each variant under a minimum size that Penpot ignores, with what to do. */
    val ignoredLimits: Map<String, Map<String, List<Pair<List<String>, String>>>> =
        variants(components).mapValues { (_, variants) ->
            variants.mapValues { (_, variant) ->
                variant.child("root")?.let(PenpotIgnoredLimits::messages).orEmpty()
            }
        }

    private val components: JsonObject = calendars.components

    private val screens: JsonObject? =
        screens
            ?.let(calendars::screens)
            ?.let(PenpotStyledValues::inScreens)
            ?.let(PenpotItemStyles::inScreens)

    /**
     * The variants of each component of [components] that isn't written by hand, by their label.
     */
    private fun variants(components: JsonObject): Map<String, Map<String, JsonObject>> =
        components.child("components").orEmpty().mapValues { (_, variants) ->
            (variants as? JsonArray)
                .orEmpty()
                .filterIsInstance<JsonObject>()
                .filterNot { it.facts.isCustom }
                .associateBy {
                    val properties: JsonObject = it.child("properties") ?: JsonObject(emptyMap())
                    properties.keys.joinToString { key -> "$key=${properties.string(key)}" }
                }
        }

    /** If the screens click a copy of a component that isn't clicked itself. */
    val screensHaveClicks: Boolean by lazy {
        this.screens?.let(PenpotClickEffects::isInScreens) == true
    }

    /** The components, whose clicks have effects with [screensHaveClicks]. */
    fun components(screensHaveClicks: Boolean = this.screensHaveClicks): PenpotGeneratedComponents {
        val parsedTokens: PenpotTokens = PenpotTokens.parse(tokens)
        val themes = PenpotThemes(parsedTokens)
        // First the ones that the design uses: others can have the same value, as the ones of
        // Material
        val typographies: Set<String> = buildSet { addTypographies(components) }
        val sources: List<PenpotComponent> =
            PenpotComponents.parse(components) { style ->
                val same: List<String> = themes.typographiesOf(style)
                same.filter { it in typographies }.ifEmpty { same }.singleOrNull()
            }
        return PenpotComponentGenerator(
                sources = sources,
                tokens = parsedTokens,
                config = config,
                drawings = PenpotComponents.parseDrawings(components),
                screenHiddenLayers = screens?.let(PenpotScreenHiddenLayers::of).orEmpty(),
                screenWrappedTexts = screens?.let(PenpotTextLines::ofScreens).orEmpty(),
                screenLimitedTexts = screens?.let(PenpotTextLines::limitedInScreens).orEmpty(),
                screenCollapsedTexts = screens?.let(PenpotCollapse::inScreens).orEmpty(),
                screenSizedLists =
                    screens?.let { PenpotItemSizes.inScreens(it, sources) }.orEmpty(),
                screenStyledLayers = screens?.let(PenpotLayerStyles::inScreens).orEmpty(),
                screensHaveClicks = screensHaveClicks,
                screensHaveIcons = screens?.let(PenpotScreenDrawings::hasIcons) == true,
            )
            .generate()
            .copy(calendars = calendars.mains)
    }

    /** The [screens], which call the generated [components]. */
    fun screens(
        screens: JsonObject,
        components: PenpotGeneratedComponents,
        stringResources: PenpotResources?,
        exampleKey: (String) -> String? = { null },
        referenceScales: Map<String, Double> = PenpotScreenReferences.DefaultScales,
        readsUnfinished: Boolean = false,
        allowsMissing: Boolean = false,
    ): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens = calendars.screens(screens),
                tokensJson = tokens,
                apis = components.apis,
                handWritten = (components.skipped + components.custom.keys).toSet(),
                packageName = config.packageName,
                themeName = config.themeName,
                referenceScales = referenceScales,
                stringResources = stringResources,
                exampleKey = exampleKey,
                failed = components.violations.map { it.component }.toSet(),
                readsUnfinished = readsUnfinished,
                componentFiles = components.sharedFiles,
                masks =
                    PenpotComponents.parseDrawings(this.components)
                        .images
                        .mapNotNull { image -> image.mask?.let { image.name to it } }
                        .toMap(),
                fonts = config.fonts,
                allowsMissing = allowsMissing,
                isInspected = config.inspector,
            )
            .generate()

    /** Adds the typography tokens that [element] has, wherever they are. */
    private fun MutableSet<String>.addTypographies(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                element.string("typography")?.let(::add)
                element.values.forEach { addTypographies(it) }
            }
            is JsonArray -> element.forEach { addTypographies(it) }
            is JsonPrimitive -> Unit
        }
    }

    companion object {

        /**
         * The theme of [tokens], which reads the icons and the images of [components], null without
         * them. It fails with everything that is wrong in the tokens.
         */
        fun theme(
            tokens: String,
            components: JsonObject?,
            config: PenpotComponentsConfig,
            tokenVisibility: String,
            material3: PenpotMaterial3Config?,
        ): PenpotGeneratedCode {
            val drawings: PenpotGeneratedDrawings? = components?.let {
                PenpotDrawingGenerator(
                        drawings = PenpotComponents.parseDrawings(it),
                        config = config,
                    )
                    .generate()
            }
            return PenpotComposeGenerator(
                    tokens = PenpotTokens.parse(tokens),
                    config =
                        PenpotGeneratorConfig(
                            packageName = config.packageName,
                            name = config.themeName,
                            tokenVisibility = tokenVisibility,
                            material3 = material3,
                            hasIcons = drawings?.icons.orEmpty().isNotEmpty(),
                            hasImages = drawings?.images.orEmpty().isNotEmpty(),
                            material3Theme =
                                components?.let {
                                    config.material3ThemeOf(PenpotComponents.parse(it))
                                },
                        ),
                )
                .generate()
        }
    }
}
