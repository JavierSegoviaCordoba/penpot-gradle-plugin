package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotDrawingNameSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotIconSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.check

internal data class PenpotGeneratedDrawings(
    val files: List<PenpotGeneratedFile>,
    /** The files of the images for the directory `drawable` of the resources of Compose. */
    val drawables: List<PenpotGeneratedFile>,
    /** How the code reads each icon from the theme, as `icon.home`. */
    val icons: List<String>,
    /** How the code reads each image from the theme, as `image.illustration.city.ratio2_1`. */
    val images: List<String>,
    /** The Penpot names of the ones whose annotation has the line `@codegen: skip`. */
    val skipped: List<String>,
    val violations: List<PenpotComponentViolation>,
)

/**
 * Generates the icons and the images of the theme, which `SampleTheme.icon` and `SampleTheme.image`
 * read:
 * - an icon is an `ImageVector` in black, which each copy tints, named as its `name` property, as
 *   `icon.home`, or as its component, as `icon.apple`;
 * - an image is a `Painter` in its own colors, named as its component and the values of its
 *   properties, as `image.google` and `image.illustration.city.ratio2_1`.
 *
 * Both are created the first time that they are read. With [PenpotComponentsConfig.resources], each
 * image is a vector drawable of the resources of Compose, which the code reads by itself; without
 * them, as without the Compose plugin, it is an `ImageVector` in its own file. The paths are SVG
 * data, as the calls of a large drawing don't fit in a JVM method.
 *
 * An image with a color of the theme that changes with it, as a QR code that is light in a dark
 * theme, is always an `ImageVector`, which takes those colors: a resource has them fixed.
 *
 * One that can't be drawn is a violation and a crossed box of its size, so what reads it compiles.
 */
internal class PenpotDrawingGenerator(
    private val drawings: PenpotDrawings,
    private val config: PenpotComponentsConfig,
    /** The colors of the theme, null to draw them all as the default one does. */
    private val themes: PenpotThemes? = null,
) {

    private val theme: String = config.themeName.toPascalName()

    private val violations: MutableList<PenpotComponentViolation> = mutableListOf()

    private val skipped: MutableList<String> = mutableListOf()

    fun generate(): PenpotGeneratedDrawings {
        val icons: List<PenpotNamedDrawing> = valid(icons(), what = "icon")
        val images: List<PenpotNamedDrawing> = valid(images(), what = "image")
        val files: List<PenpotGeneratedFile> =
            (if (icons.isEmpty()) emptyList() else listOf(iconsFile(icons))) +
                (if (images.isEmpty()) emptyList() else listOf(imagesFile(images))) +
                images
                    .filter { config.resources == null || it.themeColors().isNotEmpty() }
                    .map(::imageFile)
        return PenpotGeneratedDrawings(
            files = files,
            drawables =
                if (config.resources == null) emptyList()
                else images.filter { it.themeColors().isEmpty() }.map(::drawable),
            icons = icons.map { it.access("icon") },
            images = images.map { it.access("image") },
            skipped = skipped,
            violations = violations,
        )
    }

    /**
     * The color tokens that change with the theme, by the name of the parameter that takes each.
     */
    private fun PenpotNamedDrawing.themeColors(): Map<String, String> {
        // The theme paints a mask in each component
        if (themes == null || isMask) return emptyMap()
        return drawing.layers
            .flatMap { it.paints }
            .filter { it.gradient == null }
            .mapNotNull { it.token }
            .distinct()
            .filter { themes.valuesOf(it).size > 1 }
            .associateBy { it.toCamelName() }
    }

    private fun PenpotNamedDrawing.access(property: String): String =
        (listOf(property) + path).joinToString(".")

    private fun violation(component: String, rule: PenpotComponentRule, message: String) {
        violations += PenpotComponentViolation(component, rule, message)
    }

    /** The components to generate: the included ones that aren't excluded nor skipped. */
    private fun List<PenpotDrawnComponent>.selected(): List<PenpotDrawnComponent> = filter {
        config.generates(it.name)
    }
        .filter { component ->
            val isSkipped: Boolean = component.drawings.all { it.marks.skipsCodegen }
            if (isSkipped) skipped += component.name
            else violations += PenpotRules.drawings.check(component)
            !isSkipped
        }

    // region names

    private fun icons(): List<PenpotNamedDrawing> =
        drawings.icons.selected().flatMap { component ->
            val named: List<PenpotNamedDrawing> =
                component.drawings.map { drawing ->
                    val variant: Map<String, String> =
                        drawing.variants.first().filterKeys { it == PenpotComponents.IconName }
                    val name: String =
                        variant[PenpotComponents.IconName] ?: component.name.shortName()
                    PenpotNamedDrawing(
                        component.name,
                        variant,
                        listOf(name.toDrawingName()),
                        drawing,
                    )
                }
            // The variants of an icon with other colors are one drawing
            named
                .groupBy { it.path }
                .values
                .map { same ->
                    val first: PenpotNamedDrawing = same.first()
                    val colors: List<String> = same.flatMap { it.drawing.colors }.distinct()
                    val subject =
                        PenpotIconSubject(
                            label = first.label,
                            colors = colors,
                            variants = same.map { label(it.drawing.variants.first()) },
                            imagesGroup = config.imagesGroup,
                            nameProperty = PenpotComponents.IconName,
                        )
                    val found: List<PenpotComponentViolation> = PenpotRules.icons.check(subject)
                    if (found.isNotEmpty()) {
                        violations += found
                        return@map first.boxed()
                    }
                    first
                }
        }

    private fun images(): List<PenpotNamedDrawing> =
        drawings.images.selected().flatMap { component ->
            component.drawings.map { drawing ->
                val variant: Map<String, String> = drawing.variants.first()
                val values: List<String> = variant.map { (property, value) ->
                    // `1:1` can't be a name, so it is the `ratio` 1:1
                    val isName: Boolean = value.firstOrNull()?.isLetter() == true
                    (if (isName) value else "$property $value").toDrawingName()
                }
                val path: List<String> = listOf(component.name.shortName().toDrawingName()) + values
                PenpotNamedDrawing(
                    component.name,
                    variant,
                    path,
                    drawing,
                    isMask = component.mask != null,
                )
            }
        }

    private fun String.shortName(): String = substringAfterLast("/").trim()

    private fun label(variant: Map<String, String>): String =
        variant.entries.joinToString { (name, value) -> "$name=$value" }

    /**
     * The ones with a name, once each one, without the ones that have the name of a group of
     * others: the ones that can't be drawn are boxes.
     */
    private fun valid(all: List<PenpotNamedDrawing>, what: String): List<PenpotNamedDrawing> {
        // Two paths can be one file, as `city.map` and `cityMap`
        val byPath: Map<String, List<PenpotNamedDrawing>> = all.groupBy { it.fileName() }
        val groups: Set<String> =
            all.flatMap { named ->
                    (1 until named.path.size).map { size ->
                        (listOf(what) + named.path.take(size)).joinToString(".")
                    }
                }
                .toSet()
        return all.mapNotNull { named ->
            val access: String = named.access(what)
            val same: List<PenpotNamedDrawing> = byPath.getValue(named.fileName()) - named
            val isNameless: Boolean = named.path.any { it.isEmpty() }
            val subject =
                PenpotDrawingNameSubject(
                    label = named.label,
                    access = "${theme}Theme.$access",
                    isNameless = isNameless,
                    namesakes = same.map { it.label },
                    isGroup = access in groups,
                )
            violations += PenpotRules.drawingNames.check(subject)
            named.drawing.unsupported.forEach {
                violation(named.label, PenpotComponentRule.Unsupported, it)
            }
            val isEmpty: Boolean =
                named.drawing.layers.isEmpty() && named.drawing.unsupported.isEmpty()
            if (isEmpty) {
                violation(named.label, PenpotComponentRule.Layers, "it has nothing drawn")
            }
            when {
                isNameless || access in groups -> null
                same.isNotEmpty() ->
                    named.boxed().takeIf { named === byPath.getValue(named.fileName()).first() }
                named.drawing.unsupported.isNotEmpty() || isEmpty -> named.boxed()
                else -> named
            }
        }
    }

    // endregion

    // region files

    private fun file(
        name: String,
        what: String,
        imports: Set<String>,
        body: String,
    ): PenpotGeneratedFile =
        PenpotGeneratedFile(
            fileName = "$name.kt",
            content = buildString {
                    appendLine(
                        "// Generated by the Penpot Gradle plugin from $what. Do not edit it."
                    )
                    appendLine()
                    if (config.packageName.isNotBlank()) {
                        appendLine("package ${config.packageName}")
                        appendLine()
                    }
                    imports.sorted().forEach { appendLine("import $it") }
                    appendLine()
                    append(body)
                }
                    .trimEnd() + "\n",
        )

    private fun iconsFile(icons: List<PenpotNamedDrawing>): PenpotGeneratedFile {
        val imports: MutableSet<String> = VectorImports.toMutableSet()
        val name = "${theme}Icons"
        val body: String = buildString {
            appendLine("/**")
            appendLine(
                " * The icons of the Penpot group `${config.iconsGroup}`, black to be tinted, as"
            )
            appendLine(
                " * `${theme}Theme.${icons.first().access("icon")}`. Each one is created the first time"
            )
            appendLine(" * that it is read.")
            appendLine(" */")
            appendLine("public object $name {")
            icons
                .sortedBy { it.path.single() }
                .forEachIndexed { index, icon ->
                    if (index > 0) appendLine()
                    val property: String = icon.path.single()
                    appendLine("    /** The Penpot icon `${icon.label}`. */")
                    appendLine("    public val $property: ImageVector by lazy {")
                    appendVector(icon, name = property.removeSurrounding("`"), "        ", imports)
                    appendLine("    }")
                }
            appendLine("}")
        }
        return file(name, "the Penpot icons", imports, body)
    }

    /** The names of the images, in an object for each part of their path. */
    private fun imagesFile(images: List<PenpotNamedDrawing>): PenpotGeneratedFile {
        val resources: PenpotResources? = config.resources
        val (themed: List<PenpotNamedDrawing>, fixed: List<PenpotNamedDrawing>) =
            images.partition { it.themeColors().isNotEmpty() }
        val imports: Set<String> = buildSet {
            add("androidx.compose.runtime.Composable")
            add("androidx.compose.ui.graphics.painter.Painter")
            if (themed.isNotEmpty()) {
                add("androidx.compose.runtime.remember")
                add("androidx.compose.ui.graphics.Color")
                add("androidx.compose.ui.graphics.vector.ImageVector")
            }
            if (themed.isNotEmpty() || resources == null) {
                add("androidx.compose.ui.graphics.vector.rememberVectorPainter")
            }
            if (resources != null && fixed.isNotEmpty()) {
                add("org.jetbrains.compose.resources.painterResource")
                add("${resources.packageName}.${resources.className}")
                fixed.forEach { add("${resources.packageName}.${it.resourceName()}") }
            }
        }
        fun painter(image: PenpotNamedDrawing): String {
            val colors: List<String> =
                image.themeColors().values.map { "${theme}Theme.${PenpotTokenFolder.path(it)}" }
            return when {
                colors.isNotEmpty() -> {
                    val keys: String = colors.joinToString()
                    "penpotThemed(listOf($keys)) { ${image.vectorName()}(${colors.indices.joinToString { "it[$it]" }}) }"
                }
                resources == null -> "rememberVectorPainter(${image.vectorName()})"
                else -> "painterResource(${resources.className}.drawable.${image.resourceName()})"
            }
        }
        val name = "${theme}Images"
        fun StringBuilder.appendGroup(group: List<PenpotNamedDrawing>, depth: Int) {
            val indent: String = "    ".repeat(depth)
            group
                .groupBy { it.path[depth - 1] }
                .entries
                .forEachIndexed { index, (property, list) ->
                    if (index > 0) appendLine()
                    val image: PenpotNamedDrawing? =
                        list.singleOrNull()?.takeIf { it.path.size == depth }
                    if (image != null) {
                        appendLine("$indent/** The Penpot image `${image.label}`. */")
                        appendLine("${indent}public val $property: Painter")
                        appendLine("$indent    @Composable get() = ${painter(image)}")
                    } else {
                        val type: String = "${property.toPascalName()}Images"
                        val parts: List<String> = list.first().path.take(depth)
                        val what: String = (listOf("image") + parts).joinToString(".")
                        appendLine("$indent/** The images of `${theme}Theme.$what`. */")
                        appendLine("${indent}public val $property: $type")
                        appendLine("$indent    get() = $type")
                        appendLine()
                        appendLine("$indent/** The images of `${theme}Theme.$what`. */")
                        appendLine("${indent}public object $type {")
                        appendGroup(list, depth + 1)
                        appendLine("$indent}")
                    }
                }
        }
        val body: String = buildString {
            appendLine("/**")
            appendLine(
                " * The images of the Penpot group `${config.imagesGroup}`, in their own colors, as"
            )
            appendLine(
                " * `${theme}Theme.${images.first().access("image")}`. Each one is created the first"
            )
            appendLine(" * time that it is read.")
            appendLine(" */")
            appendLine("public object $name {")
            appendGroup(images, depth = 1)
            appendLine("}")
            if (themed.isNotEmpty()) {
                appendLine()
                append(Themed)
            }
        }
        return file(name, "the Penpot images", imports, body)
    }

    private fun imageFile(image: PenpotNamedDrawing): PenpotGeneratedFile {
        val imports: MutableSet<String> = VectorImports.toMutableSet()
        val property: String = image.vectorName()
        val body: String = buildString {
            appendLine(
                if (!image.isMask) "/** The Penpot image `${image.label}`. */"
                else
                    "/** The Penpot image `${image.label}`, a mask that the theme paints in each component. */"
            )
            val colors: Map<String, String> = image.themeColors()
            if (colors.isEmpty()) {
                appendLine("internal val $property: ImageVector by lazy {")
                appendVector(image, name = property, "    ", imports)
                appendLine("}")
            } else {
                imports += "androidx.compose.ui.graphics.Color"
                appendLine("internal fun $property(")
                colors.keys.forEach { appendLine("    $it: Color,") }
                appendLine("): ImageVector =")
                appendVector(image, name = property, "    ", imports, colors)
            }
        }
        return file(property.toPascalName(), "the Penpot image `${image.label}`", imports, body)
    }

    /** The vector drawable of an image, as `illustration_city_ratio2_1.xml`. */
    private fun drawable(image: PenpotNamedDrawing): PenpotGeneratedFile =
        PenpotGeneratedFile(
            fileName = "${image.fileName()}.xml",
            content =
                PenpotVectorDrawable.write(
                    // `--` can't be in a comment of XML
                    comment =
                        "Generated by the Penpot Gradle plugin from the Penpot image " +
                            "`${image.label.replace("--", "- -")}`. Do not edit it.",
                    width = image.drawing.width,
                    height = image.drawing.height,
                    // The theme paints the board of a mask
                    layers = if (image.isMask) image.drawing.maskLayers else image.drawing.layers,
                ),
        )

    /** The name of the file of an image, as `illustration_city_ratio2_1`. */
    private fun PenpotNamedDrawing.fileName(): String =
        path.joinToString("_") { part ->
            part
                .removeSurrounding("`")
                .replace(Regex("(?<=[^\\p{Lu}_])(?=\\p{Lu})"), "_")
                .lowercase()
        }

    /**
     * The property of the resources with an image, as `Res.drawable.illustration_city_ratio2_1`.
     */
    private fun PenpotNamedDrawing.resourceName(): String =
        fileName().let { if (it.isKeyword()) "`$it`" else it }

    /** The property with the vector of an image, as `illustrationCityRatio2_1Vector`. */
    private fun PenpotNamedDrawing.vectorName(): String =
        path
            .mapIndexed { index, part ->
                val name: String = part.removeSurrounding("`")
                if (index == 0) name else name.replaceFirstChar(Char::uppercaseChar)
            }
            .joinToString("") + "Vector"

    // endregion

    private companion object {

        /** What paints an image with the colors of the theme, once for each theme. */
        val Themed: String =
            """
            |/** The image that [vector] draws with the [colors] of the theme. */
            |@Composable
            |private fun penpotThemed(colors: List<Color>, vector: (List<Color>) -> ImageVector): Painter =
            |    rememberVectorPainter(remember(colors) { vector(colors) })
            |"""
                .trimMargin()

        val VectorImports: Set<String> =
            setOf(
                "androidx.compose.ui.graphics.vector.ImageVector",
                "androidx.compose.ui.graphics.vector.addPathNodes",
                "androidx.compose.ui.unit.dp",
            )
    }
}
