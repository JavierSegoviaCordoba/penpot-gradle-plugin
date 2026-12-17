package com.javiersc.penpot.gradle.plugin.internal

internal data class PenpotGeneratedDrawings(
    val files: List<PenpotGeneratedFile>,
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
 * Both are created the first time that they are read. Each image is in its own file, so an app that
 * uses some doesn't have the others after it is minified. The paths are SVG data, as the calls of a
 * large drawing don't fit in a JVM method.
 */
internal class PenpotDrawingGenerator(
    private val drawings: PenpotDrawings,
    private val config: PenpotComponentsConfig,
) {

    private val theme: String = config.themeName.toPascalName()

    private val violations: MutableList<PenpotComponentViolation> = mutableListOf()

    private val skipped: MutableList<String> = mutableListOf()

    /** A drawing with the [path] of names that read it, and its name in Penpot. */
    private class Named(
        val component: String,
        val variant: Map<String, String>,
        val path: List<String>,
        val drawing: PenpotDrawing,
    ) {
        /** Its name in Penpot, as `Icons / icon (name=home)`. */
        val label: String =
            if (variant.isEmpty()) component
            else
                "$component (" +
                    variant.entries.joinToString { (name, value) -> "$name=$value" } +
                    ")"
    }

    fun generate(): PenpotGeneratedDrawings {
        val icons: List<Named> = valid(icons(), what = "icon")
        val images: List<Named> = valid(images(), what = "image")
        val files: List<PenpotGeneratedFile> =
            (if (icons.isEmpty()) emptyList() else listOf(iconsFile(icons))) +
                (if (images.isEmpty()) emptyList() else listOf(imagesFile(images))) +
                images.map(::imageFile)
        return PenpotGeneratedDrawings(
            files = files,
            icons = icons.map { it.access("icon") },
            images = images.map { it.access("image") },
            skipped = skipped,
            violations = violations,
        )
    }

    private fun Named.access(property: String): String = (listOf(property) + path).joinToString(".")

    private fun violation(component: String, rule: PenpotComponentRule, message: String) {
        violations += PenpotComponentViolation(component, rule, message)
    }

    /** The components to generate: the included ones that aren't excluded nor skipped. */
    private fun List<PenpotDrawnComponent>.selected(): List<PenpotDrawnComponent> = filter {
        config.generates(it.name)
    }
        .filter { component ->
            val isSkipped: Boolean = component.drawings.all { it.marks.skipsCodegen }
            if (isSkipped) skipped += component.name else checkMarks(component)
            !isSkipped
        }

    /** An icon or an image can only be skipped: it has no click nor text. */
    private fun checkMarks(component: PenpotDrawnComponent) {
        val errors: List<String> = component.drawings.flatMap { it.marks.errors }
        val marks: List<String> =
            component.drawings
                .flatMap { it.marks.marks }
                .distinct()
                .map { mark ->
                    if (mark == PenpotMarks.mark(PenpotMarks.Codegen, "skip")) {
                        "the annotation of some variants has `$mark`: add it to every variant, or " +
                            "remove it"
                    } else {
                        "the annotation has `$mark`, which is for a component that isn't an icon " +
                            "nor an image: remove it"
                    }
                }
        (errors.distinct() + marks).forEach {
            violation(component.name, PenpotComponentRule.Annotations, it)
        }
    }

    // region names

    private fun icons(): List<Named> =
        drawings.icons.selected().flatMap { component ->
            val named: List<Named> =
                component.drawings.map { drawing ->
                    val variant: Map<String, String> =
                        drawing.variants.first().filterKeys { it == PenpotComponents.IconName }
                    val name: String =
                        variant[PenpotComponents.IconName] ?: component.name.shortName()
                    Named(component.name, variant, listOf(name.toCamelName()), drawing)
                }
            // The variants of an icon with other colors are one drawing
            named
                .groupBy { it.path }
                .values
                .mapNotNull { same ->
                    val first: Named = same.first()
                    val colors: List<String> = same.flatMap { it.drawing.colors }.distinct()
                    if (colors.isNotEmpty()) {
                        violation(
                            first.label,
                            PenpotComponentRule.Icons,
                            "its drawing has the colors ${colors.joinToString { "`$it`" }}, and an " +
                                "icon has one, which the code tints: move it to the group of the " +
                                "images, `${config.imagesGroup}`, or use one color",
                        )
                        return@mapNotNull null
                    }
                    if (same.size > 1) {
                        val variants: String =
                            same.joinToString(" and ") { "`${label(it.drawing.variants.first())}`" }
                        violation(
                            first.label,
                            PenpotComponentRule.Icons,
                            "the variants $variants have different drawings, and an icon has one: " +
                                "give each one its name in the property " +
                                "`${PenpotComponents.IconName}`, or the same drawing",
                        )
                        return@mapNotNull null
                    }
                    first
                }
        }

    private fun images(): List<Named> =
        drawings.images.selected().flatMap { component ->
            component.drawings.map { drawing ->
                val variant: Map<String, String> = drawing.variants.first()
                val values: List<String> = variant.map { (property, value) ->
                    // `1:1` can't be a name, so it is the `ratio` 1:1
                    val isName: Boolean = value.firstOrNull()?.isLetter() == true
                    (if (isName) value else "$property $value").toCamelName()
                }
                val path: List<String> = listOf(component.name.shortName().toCamelName()) + values
                Named(component.name, variant, path, drawing)
            }
        }

    private fun String.shortName(): String = substringAfterLast("/").trim()

    private fun label(variant: Map<String, String>): String =
        variant.entries.joinToString { (name, value) -> "$name=$value" }

    /** The ones that can be drawn and have a name that no other one has. */
    private fun valid(all: List<Named>, what: String): List<Named> {
        val byPath: Map<String, List<Named>> = all.groupBy { it.access(what) }
        val groups: Set<String> =
            all.flatMap { named ->
                    (1 until named.path.size).map { size ->
                        (listOf(what) + named.path.take(size)).joinToString(".")
                    }
                }
                .toSet()
        return all.filter { named ->
            val access: String = named.access(what)
            val same: List<Named> = byPath.getValue(access) - named
            val nameless: String? = named.path.firstOrNull { it.isEmpty() || it.first().isDigit() }
            val message: String? =
                when {
                    nameless != null ->
                        "its name in the code would be `$nameless`, which isn't a name: start it " +
                            "with a letter"
                    same.isNotEmpty() ->
                        "it is `${theme}Theme.$access`, as " +
                            "${same.joinToString { "`${it.label}`" }}: rename one"
                    access in groups ->
                        "it is `${theme}Theme.$access`, which has other images inside: rename one"
                    else -> null
                }
            if (message != null) violation(named.label, PenpotComponentRule.Names, message)
            named.drawing.unsupported.forEach {
                violation(named.label, PenpotComponentRule.Unsupported, it)
            }
            val isEmpty: Boolean =
                named.drawing.layers.isEmpty() && named.drawing.unsupported.isEmpty()
            if (isEmpty) {
                violation(named.label, PenpotComponentRule.Layers, "it has nothing drawn")
            }
            message == null && named.drawing.unsupported.isEmpty() && !isEmpty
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

    private fun iconsFile(icons: List<Named>): PenpotGeneratedFile {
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
    private fun imagesFile(images: List<Named>): PenpotGeneratedFile {
        val imports: Set<String> =
            setOf(
                "androidx.compose.runtime.Composable",
                "androidx.compose.ui.graphics.painter.Painter",
                "androidx.compose.ui.graphics.vector.rememberVectorPainter",
            )
        val name = "${theme}Images"
        fun StringBuilder.appendGroup(group: List<Named>, depth: Int) {
            val indent: String = "    ".repeat(depth)
            group
                .groupBy { it.path[depth - 1] }
                .entries
                .forEachIndexed { index, (property, list) ->
                    if (index > 0) appendLine()
                    val image: Named? = list.singleOrNull()?.takeIf { it.path.size == depth }
                    if (image != null) {
                        appendLine("$indent/** The Penpot image `${image.label}`. */")
                        appendLine("${indent}public val $property: Painter")
                        appendLine(
                            "$indent    @Composable get() = " +
                                "rememberVectorPainter(${image.vectorName()})"
                        )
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
        }
        return file(name, "the Penpot images", imports, body)
    }

    private fun imageFile(image: Named): PenpotGeneratedFile {
        val imports: MutableSet<String> = VectorImports.toMutableSet()
        val property: String = image.vectorName()
        val body: String = buildString {
            appendLine(
                if (image.drawing.mask == null) "/** The Penpot image `${image.label}`. */"
                else
                    "/** The Penpot image `${image.label}`, a mask that the theme paints in each component. */"
            )
            appendLine("internal val $property: ImageVector by lazy {")
            appendVector(image, name = property, "    ", imports)
            appendLine("}")
        }
        return file(property.toPascalName(), "the Penpot image `${image.label}`", imports, body)
    }

    /** The property with the vector of an image, as `illustrationCityRatio2_1Vector`. */
    private fun Named.vectorName(): String =
        path
            .mapIndexed { index, part ->
                val name: String = part.removeSurrounding("`")
                if (index == 0) name else name.replaceFirstChar(Char::uppercaseChar)
            }
            .joinToString("") + "Vector"

    // endregion

    // region vectors

    private fun StringBuilder.appendVector(
        named: Named,
        name: String,
        indent: String,
        imports: MutableSet<String>,
    ) {
        val drawing: PenpotDrawing = named.drawing
        appendLine("${indent}ImageVector.Builder(")
        appendLine("$indent        name = \"$name\",")
        appendLine("$indent        defaultWidth = ${drawing.width.short()}.dp,")
        appendLine("$indent        defaultHeight = ${drawing.height.short()}.dp,")
        appendLine("$indent        viewportWidth = ${drawing.width.short()}f,")
        appendLine("$indent        viewportHeight = ${drawing.height.short()}f,")
        appendLine("$indent    )")
        appendLine("$indent    .apply {")
        // The theme paints the board of a mask
        val layers: List<PenpotDrawingLayer> =
            if (drawing.mask != null) drawing.maskLayers else drawing.layers
        layers.forEach { appendLayer(it, "$indent        ", imports) }
        appendLine("$indent    }")
        appendLine("$indent    .build()")
    }

    private fun StringBuilder.appendLayer(
        layer: PenpotDrawingLayer,
        indent: String,
        imports: MutableSet<String>,
    ) {
        when (layer) {
            is PenpotDrawnClip -> {
                imports += "androidx.compose.ui.graphics.vector.group"
                appendLine("${indent}group(clipPathData = addPathNodes(\"${layer.data}\")) {")
                layer.layers.forEach { appendLayer(it, "$indent    ", imports) }
                appendLine("$indent}")
            }
            is PenpotDrawnPath -> {
                appendLine("${indent}addPath(")
                appendLine("$indent    pathData = addPathNodes(\"${layer.data}\"),")
                if (layer.isEvenOdd) {
                    imports += "androidx.compose.ui.graphics.PathFillType"
                    appendLine("$indent    pathFillType = PathFillType.EvenOdd,")
                }
                layer.fill?.let { fill ->
                    appendLine("$indent    fill = ${brush(fill, imports)},")
                    if (fill.opacity != 1.0) {
                        appendLine("$indent    fillAlpha = ${fill.opacity.short()}f,")
                    }
                }
                layer.stroke?.let { appendStroke(it, "$indent    ", imports) }
                appendLine("$indent)")
            }
        }
    }

    private fun StringBuilder.appendStroke(
        stroke: PenpotDrawnStroke,
        indent: String,
        imports: MutableSet<String>,
    ) {
        appendLine("${indent}stroke = ${brush(stroke.paint, imports)},")
        if (stroke.paint.opacity != 1.0) {
            appendLine("${indent}strokeAlpha = ${stroke.paint.opacity.short()}f,")
        }
        appendLine("${indent}strokeLineWidth = ${stroke.width.short()}f,")
        stroke.cap?.let { cap ->
            imports += "androidx.compose.ui.graphics.StrokeCap"
            appendLine("${indent}strokeLineCap = StrokeCap.${cap.toPascalName()},")
        }
        stroke.join?.let { join ->
            imports += "androidx.compose.ui.graphics.StrokeJoin"
            appendLine("${indent}strokeLineJoin = StrokeJoin.${join.toPascalName()},")
        }
        stroke.miter?.let { appendLine("${indent}strokeLineMiter = ${it.short()}f,") }
    }

    private fun brush(paint: PenpotPaint, imports: MutableSet<String>): String {
        imports += "androidx.compose.ui.graphics.Color"
        val gradient: PenpotDrawnGradient? = paint.gradient
        if (gradient == null) {
            imports += "androidx.compose.ui.graphics.SolidColor"
            return "SolidColor(${paint.color?.let { color(it, 1.0) } ?: "Color.Black"})"
        }
        imports += "androidx.compose.ui.graphics.Brush"
        imports += "androidx.compose.ui.geometry.Offset"
        fun offset(x: Double, y: Double): String = "Offset(${x.short()}f, ${y.short()}f)"
        val stops: String =
            gradient.stops.joinToString { stop ->
                "${stop.offset.short()}f to ${color(stop.color, stop.opacity)}"
            }
        val start: String = offset(gradient.startX, gradient.startY)
        return if (gradient.isRadial) {
            "Brush.radialGradient($stops, center = $start, radius = ${gradient.radius.short()}f)"
        } else {
            val end: String = offset(gradient.endX, gradient.endY)
            "Brush.linearGradient($stops, start = $start, end = $end)"
        }
    }

    /** `#3e8e7e` with an opacity of 1 is `Color(0xFF3E8E7E)`. */
    private fun color(hex: String, opacity: Double): String {
        val alpha: Int = Math.round(opacity.coerceIn(0.0, 1.0) * 255).toInt()
        val alphaHex: String = alpha.toString(16).padStart(2, '0')
        return "Color(0x${(alphaHex + hex.removePrefix("#")).uppercase()})"
    }

    /** `24.0` is `24`. */
    private fun Double.short(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

    // endregion

    private companion object {

        val VectorImports: Set<String> =
            setOf(
                "androidx.compose.ui.graphics.vector.ImageVector",
                "androidx.compose.ui.graphics.vector.addPathNodes",
                "androidx.compose.ui.unit.dp",
            )
    }
}
