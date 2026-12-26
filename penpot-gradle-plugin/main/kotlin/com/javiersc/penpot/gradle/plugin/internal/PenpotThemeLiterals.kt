package com.javiersc.penpot.gradle.plugin.internal

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal fun PenpotComposeGenerator.expression(
    token: PenpotToken,
    kind: ThemeKind,
    value: JsonElement,
    what: String,
    scope: ThemeScope,
): String {
    val reference: PenpotReference? = themes.referenceOrNull(token, value)
    if (reference != null) return reference(token, kind, reference, what, scope)
    return when (kind) {
        ThemeKind.Color -> color(value.text(what))
        ThemeKind.Dp -> "${number(value.text(what), what, units = setOf("px"))}.dp"
        ThemeKind.Sp -> "${number(value.text(what), what, units = setOf("px"))}.sp"
        ThemeKind.FontWeight -> "FontWeight(${fontWeight(value.text(what), what)})"
        ThemeKind.FontFamily -> family(token, value, what, scope)
        ThemeKind.TextUnit -> textUnit(value.text(what), what)
        ThemeKind.Float -> float(value.text(what), what)
        ThemeKind.TextStyle -> textStyle(token, value, scope)
        ThemeKind.Shadow -> shadow(token, value, scope)
        ThemeKind.ShadowLayers -> shadowLayers(token, value, scope)
        ThemeKind.TextDecoration -> textDecoration(value.text(what), what)
    }
}

internal fun PenpotComposeGenerator.color(text: String): String {
    imports += ThemeImports.Color
    val argb: Long =
        parseColorOrNull(text)
            ?: themeFail("`$text` is not a color the Penpot Gradle plugin can read")
    return "Color(0x${argb.toString(16).uppercase().padStart(8, '0')})"
}

internal fun PenpotComposeGenerator.number(
    text: String,
    what: String,
    units: Set<String> = emptySet(),
): String {
    val unit: String? = units.firstOrNull { text.endsWith(it) }
    val raw: String = if (unit != null) text.removeSuffix(unit).trim() else text
    val number: Double = raw.toDoubleOrNull() ?: themeFail("`$text` of `$what` is not a number")
    return number.literal()
}

internal fun PenpotComposeGenerator.float(text: String, what: String): String {
    val value: Double =
        if (text.endsWith("%")) (number(text.removeSuffix("%"), what).toDouble() / 100)
        else number(text, what).toDouble()
    return "${value.toBigDecimal().stripTrailingZeros().toPlainString()}f"
}

internal fun PenpotComposeGenerator.fontWeight(text: String, what: String): String =
    text.toIntOrNull()?.toString()
        ?: when (text.lowercase().replace("-", "").replace(" ", "")) {
            "thin",
            "hairline" -> "100"
            "extralight",
            "ultralight" -> "200"
            "light" -> "300"
            "regular",
            "normal" -> "400"
            "medium" -> "500"
            "semibold",
            "demibold" -> "600"
            "bold" -> "700"
            "extrabold",
            "ultrabold" -> "800"
            "black",
            "heavy" -> "900"
            else -> themeFail("`$text` of `$what` is not a font weight")
        }

/** A unitless number or a percentage is relative to the font size, pixels are `sp`. */
internal fun PenpotComposeGenerator.textUnit(text: String, what: String): String =
    when {
        text.endsWith("%") -> {
            imports += ThemeImports.Em
            val value: Double = number(text.removeSuffix("%"), what).toDouble() / 100
            "${value.toBigDecimal().stripTrailingZeros().toPlainString()}.em"
        }
        text.endsWith("px") -> {
            imports += ThemeImports.Sp
            "${number(text, what, units = setOf("px"))}.sp"
        }
        text.toDoubleOrNull() == 0.0 -> {
            imports += ThemeImports.Sp
            "0.sp"
        }
        else -> {
            imports += ThemeImports.Em
            "${number(text, what)}.em"
        }
    }

internal fun PenpotComposeGenerator.textDecoration(text: String, what: String): String {
    imports += ThemeImports.TextDecoration
    return when (text.lowercase()) {
        "underline" -> "TextDecoration.Underline"
        "line-through",
        "strike-through",
        "strikethrough" -> "TextDecoration.LineThrough"
        "none" -> "TextDecoration.None"
        else -> themeFail("`$text` of `$what` is not a text decoration")
    }
}

internal fun PenpotComposeGenerator.textStyle(
    token: PenpotToken,
    value: JsonElement,
    scope: ThemeScope,
): String {
    imports += ThemeImports.TextStyle
    val fields: JsonObject =
        value as? JsonObject
            ?: themeFail("The Penpot typography `${token.name}` is not a composite value: $value")
    val arguments: MutableList<String> = mutableListOf()
    fields["fontFamilies"]?.let { value ->
        val what = "fontFamilies of ${token.name}"
        arguments += "fontFamily = ${family(token, value, what, scope)}"
    }
    fun field(key: String, argument: String, kind: ThemeKind) {
        val field: JsonElement = fields[key] ?: return
        importsFor(kind)
        val what = "$key of ${token.name}"
        arguments += "$argument = ${expression(token, kind, field, what, scope)}"
    }
    field("fontSizes", "fontSize", ThemeKind.Sp)
    field("fontWeights", "fontWeight", ThemeKind.FontWeight)
    fields["lineHeights"]?.let { value ->
        importsFor(ThemeKind.TextUnit)
        arguments += "lineHeight = ${lineHeight(token, fields, value, scope)}"
        imports += ThemeImports.LineHeightStyle
        arguments += "lineHeightStyle = $lineHeightStyle"
    }
    field("letterSpacing", "letterSpacing", ThemeKind.TextUnit)
    field("textDecoration", "textDecoration", ThemeKind.TextDecoration)
    val known: Set<String> =
        setOf(
            "fontFamilies",
            "fontSizes",
            "fontWeights",
            "lineHeights",
            "letterSpacing",
            "textDecoration",
        )
    fields.keys
        .filterNot { it in known }
        .forEach { key ->
            warnings += "`$key` of the Penpot typography `${token.name}` is skipped"
        }
    return "TextStyle(${arguments.joinToString()})"
}

/**
 * The line height of a typography, as Penpot lays out each line: in whole pixels, its font size by
 * its line height rounded, as 14 for 12 × 1.2 = 14.4. Compose would keep 14.4 and round up the
 * height of the whole text, to 15. It stays relative to the font size, as `(14f / 12f).em`, so a
 * style copied with another font size keeps its proportion. A line height in pixels, or without a
 * font size, is kept; one that references other tokens is rounded by [lineHeightFunction] in the
 * theme.
 */
internal fun PenpotComposeGenerator.lineHeight(
    token: PenpotToken,
    fields: JsonObject,
    value: JsonElement,
    scope: ThemeScope,
): String {
    val what = "lineHeights of ${token.name}"
    fun kept(): String = expression(token, ThemeKind.TextUnit, value, what, scope)
    val fontSizeValue: JsonElement = fields["fontSizes"] ?: return kept()
    val isLiteral: Boolean =
        themes.referenceOrNull(token, value) == null &&
            themes.referenceOrNull(token, fontSizeValue) == null
    if (!isLiteral) {
        val fontSize: String =
            expression(token, ThemeKind.Sp, fontSizeValue, "fontSizes of ${token.name}", scope)
        imports += listOf(ThemeImports.Em, ThemeImports.TextUnit, ThemeImports.RoundToInt)
        return "$lineHeightFunction($fontSize, ${kept()})"
    }
    val multiplier: BigDecimal = relativeLineHeight(value.text(what)) ?: return kept()
    val fontSize = BigDecimal(number(fontSizeValue.text(what), what, units = setOf("px")))
    val pixels: BigDecimal = (fontSize * multiplier).setScale(0, RoundingMode.HALF_UP)
    // Penpot's own line height when it is already whole pixels, as 1.2 for a font of 20
    if ((fontSize * multiplier).compareTo(pixels) == 0) return kept()
    imports += ThemeImports.Em
    return "(${pixels.toPlainString()}f / ${fontSize.stripTrailingZeros().toPlainString()}f).em"
}

/** A line height relative to the font size, as `1.2` or `120%`, as a multiplier; else null. */
internal fun PenpotComposeGenerator.relativeLineHeight(text: String): BigDecimal? =
    when {
        text.endsWith("%") -> text.removeSuffix("%").trim().toBigDecimalOrNull()?.movePointLeft(2)
        else -> text.toBigDecimalOrNull()?.takeIf { it.signum() != 0 }
    }

internal fun PenpotComposeGenerator.shadow(
    token: PenpotToken,
    value: JsonElement,
    scope: ThemeScope,
): String {
    val layers: List<JsonElement> = if (value is JsonArray) value.toList() else listOf(value)
    val layer: JsonObject =
        layers.singleOrNull() as? JsonObject
            ?: themeFail("The Penpot shadow `${token.name}` has ${layers.size} layers")
    if (layer.isInset) {
        warnings +=
            "The Penpot shadow `${token.name}` is inset: draw it with `Modifier.innerShadow`"
    }
    return shadowLayer(token, layer, scope)
}

/**
 * A shadow of several layers, as `SampleShadowLayers(drop = listOf(…), inner = listOf(…))`, its
 * drop and inner layers in Penpot's order.
 */
internal fun PenpotComposeGenerator.shadowLayers(
    token: PenpotToken,
    value: JsonElement,
    scope: ThemeScope,
): String {
    val layers: List<JsonObject> =
        (value as? JsonArray ?: listOf(value)).map {
            it as? JsonObject
                ?: themeFail("A layer of the Penpot shadow `${token.name}` is not one")
        }
    val (inner: List<JsonObject>, drop: List<JsonObject>) = layers.partition { it.isInset }
    fun list(layers: List<JsonObject>): String =
        if (layers.isEmpty()) "emptyList()"
        else
            layers.joinToString(prefix = "listOf(", postfix = ")") {
                shadowLayer(token, it, scope)
            }
    return "$shadowLayersClass(drop = ${list(drop)}, inner = ${list(inner)})"
}

internal fun PenpotComposeGenerator.shadowLayer(
    token: PenpotToken,
    layer: JsonObject,
    scope: ThemeScope,
): String {
    imports +=
        listOf(ThemeImports.Shadow, ThemeImports.DpOffset, ThemeImports.Dp, ThemeImports.DpExt)
    fun dp(key: String): String {
        val field: JsonElement = layer[key] ?: return "0.dp"
        return expression(token, ThemeKind.Dp, field, "$key of ${token.name}", scope)
    }
    val colorField: JsonElement =
        layer["color"] ?: themeFail("The Penpot shadow `${token.name}` has no color")
    val color: String =
        expression(token, ThemeKind.Color, colorField, "color of ${token.name}", scope)
    return "Shadow(radius = ${dp("blur")}, color = $color, spread = ${dp("spread")}, " +
        "offset = DpOffset(x = ${dp("offsetX")}, y = ${dp("offsetY")}))"
}

internal fun PenpotComposeGenerator.importsFor(kind: ThemeKind) {
    imports +=
        when (kind) {
            ThemeKind.Color -> listOf(ThemeImports.Color)
            ThemeKind.Dp -> listOf(ThemeImports.Dp, ThemeImports.DpExt)
            ThemeKind.Sp -> listOf(ThemeImports.TextUnit, ThemeImports.Sp)
            ThemeKind.FontWeight -> listOf(ThemeImports.FontWeight)
            ThemeKind.FontFamily -> listOf(ThemeImports.FontFamily)
            ThemeKind.TextUnit -> listOf(ThemeImports.TextUnit)
            ThemeKind.Float -> emptyList()
            ThemeKind.TextStyle -> listOf(ThemeImports.TextStyle)
            ThemeKind.Shadow -> listOf(ThemeImports.Shadow)
            ThemeKind.ShadowLayers -> listOf(ThemeImports.Shadow)
            ThemeKind.TextDecoration -> listOf(ThemeImports.TextDecoration)
        }
}

internal data class Slot(val group: String, val property: String)
