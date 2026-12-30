package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * The parts of a design. The generation and the check of the design read it here, so the rules that
 * they find broken are the same.
 */
internal class PenpotDesign(
    private val tokens: String,
    components: String,
    /**
     * The screens file, whole for the check, or as the generation draws it: see
     * [PenpotUnderConstruction.reduced]. Null without screens.
     */
    screens: String?,
    private val config: PenpotComponentsConfig,
    val customMarks: Set<String>,
) {

    private val calendars = PenpotCalendarSizes(components, customMarks)

    /** What to say of a value without a token. */
    val hints: PenpotTokenHints = PenpotTokenHints(PenpotTokens.parse(tokens))

    /**
     * The layers of each variant of each component with values without a token. A component that is
     * written by hand isn't here: no code reads its values.
     */
    val rawValues: Map<String, Map<String, List<Pair<List<String>, JsonObject>>>> =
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

    private val components: String = calendars.componentsJson

    private val screens: String? =
        screens?.let(calendars::screens)?.let { json ->
            val root: JsonObject = Json.parseToJsonElement(json) as JsonObject
            PenpotItemStyles.inScreens(PenpotStyledValues.inScreens(root)).toString()
        }

    /**
     * The variants of each component of [components] that isn't written by hand, by their label.
     */
    private fun variants(components: String): Map<String, Map<String, JsonObject>> =
        (Json.parseToJsonElement(components) as JsonObject)
            .child("components")
            .orEmpty()
            .mapValues { (_, variants) ->
                (variants as? JsonArray)
                    .orEmpty()
                    .filterIsInstance<JsonObject>()
                    .filterNot { PenpotMarks(it.string("annotation"), customMarks).isSkipped }
                    .associateBy {
                        val properties: JsonObject =
                            it.child("properties") ?: JsonObject(emptyMap())
                        properties.keys.joinToString { key -> "$key=${properties.string(key)}" }
                    }
            }

    /**
     * The components, with [screensHaveClicks] if the screens click a copy of one that isn't
     * clicked itself.
     */
    fun components(
        screensHaveClicks: Boolean = screens?.let(PenpotClickEffects::isInScreens) == true
    ): PenpotGeneratedComponents {
        val parsedTokens: PenpotTokens = PenpotTokens.parse(tokens)
        val themes = PenpotThemes(parsedTokens)
        // First the ones that the design uses: others can have the same value, as the ones of
        // Material
        val typographies: Set<String> =
            TypographyRegex.findAll(components).map { it.groupValues[1] }.toSet()
        val sources: List<PenpotComponent> =
            PenpotComponents.parse(components, customMarks) { style ->
                val same: List<String> = themes.typographiesOf(style)
                same.filter { it in typographies }.ifEmpty { same }.singleOrNull()
            }
        return PenpotComponentGenerator(
                sources = sources,
                tokens = parsedTokens,
                config = config,
                drawings = PenpotComponents.parseDrawings(components, customMarks),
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
        screens: String,
        components: PenpotGeneratedComponents,
        stringResources: PenpotResources?,
        exampleKey: (String) -> String? = { null },
        referenceScales: Map<String, Double> = PenpotScreenReferences.DefaultScales,
        readsUnfinished: Boolean = false,
        allowsMissing: Boolean = false,
    ): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screensJson = calendars.screens(screens),
                tokensJson = tokens,
                apis = components.apis,
                handWritten = (components.skipped + components.custom.keys).toSet(),
                customMarks = customMarks,
                packageName = config.packageName,
                themeName = config.themeName,
                referenceScales = referenceScales,
                stringResources = stringResources,
                exampleKey = exampleKey,
                failed = components.violations.map { it.component }.toSet(),
                readsUnfinished = readsUnfinished,
                componentsGlow =
                    components.files.any { ".${PenpotPictureGlow.Function}(" in it.content },
                componentsText =
                    PenpotBaseText.isIn(
                        components.files.map { it.content },
                        config.themeName.toPascalName(),
                    ),
                masks =
                    PenpotComponents.parseDrawings(this.components, customMarks)
                        .images
                        .mapNotNull { image -> image.mask?.let { image.name to it } }
                        .toMap(),
                fonts = config.fonts,
                allowsMissing = allowsMissing,
                isInspected = config.inspector,
            )
            .generate()

    companion object {

        private val TypographyRegex: Regex = Regex(""""typography"\s*:\s*"([^"]+)"""")

        /**
         * The theme of [tokens], which reads the icons and the images of [components], null without
         * them. It fails with everything that is wrong in the tokens.
         */
        fun theme(
            tokens: String,
            components: String?,
            config: PenpotComponentsConfig,
            customMarks: Set<String>,
            tokenVisibility: String,
            material3: PenpotMaterial3Config?,
        ): PenpotGeneratedCode {
            val drawings: PenpotGeneratedDrawings? = components?.let {
                PenpotDrawingGenerator(
                        drawings = PenpotComponents.parseDrawings(it, customMarks),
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
                                    config.material3ThemeOf(PenpotComponents.parse(it, customMarks))
                                },
                        ),
                )
                .generate()
        }
    }
}
