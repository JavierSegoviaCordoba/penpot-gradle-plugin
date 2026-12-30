package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

internal fun PenpotScreenWriter.placedName(copy: JsonObject): String =
    placedNames[copy] ?: copyName(copy)

internal fun PenpotScreenWriter.placeholder(leaf: ScreenLeaf): String {
    if (literal > 0) return leaf.sample ?: NoSample
    // Copies with the same name are the same values: a board that gives them others has
    // to name them apart
    val isOther: Boolean = leaf.key in variantSamples && variantSamples[leaf.key] != leaf.sample
    if (isOther) {
        problem(
            PenpotScreenRule.Names,
            if (leaf.path.isEmpty())
                "the texts named `${leaf.local}` have other texts: they are one parameter of the screen, so name each text apart"
            else
                "the copies named `${leaf.path.first()}` have other values of `${(leaf.path.drop(1) + leaf.local).joinToString(" › ")}`: they are one parameter of the screen, so name each copy apart",
        )
    }
    variantSamples[leaf.key] = leaf.sample
    val existing: ScreenLeaf? = leaves[leaf.key]
    if (existing != null && existing.type != leaf.type) {
        problem(
            PenpotScreenRule.Names,
            "`${leaf.key}` is a ${leaf.type} here and a ${existing.type} in another board",
        )
    }
    if (existing == null) leaves[leaf.key] = leaf
    imports += leaf.imports
    return "\u0001${leaf.key}\u0001"
}

/**
 * The code of a [text] of the design, whose parameter would be [leaf]: a string of the resources if
 * it is fixed, with its data as parameters, or the parameter if it is data. [node] is the layer
 * with the text, of [component].
 */
internal fun PenpotScreenWriter.textCode(
    leaf: ScreenLeaf,
    text: String,
    node: JsonObject?,
    component: String? = null,
    role: PenpotTextRole = PenpotTextRole.Text,
): String {
    if (generator.strings == null || generator.stringRules == null) return placeholder(leaf)
    val rule: PenpotTextRule = generator.stringRules.rule(node)
    val layer: String =
        (if (component == null && leaf.path.isEmpty()) leaf.local else node?.string("name"))
            ?: leaf.local
    val where: String = "`${(leaf.path + layer).filter(String::isNotEmpty).joinToString(" › ")}`"
    val values: Map<String, String>? = rule.form?.values(text)
    if (rule.form != null && values == null) {
        // The text of a copy can be another one than the one that its main says
        if (rule.sayingMain != null) {
            return textCode(leaf, text, layer, where, rule.unsaid(), component, role)
        }
        problem(
            PenpotScreenRule.Texts,
            "$where says `$text`, which isn't as its string, `${listOfNotNull(rule.form.one, rule.form.other).joinToString(" | ")}`: write the same one in both",
        )
        return placeholder(leaf)
    }
    return textCode(leaf, text, layer, where, rule, component, role, values.orEmpty())
}

internal fun PenpotScreenWriter.textCode(
    leaf: ScreenLeaf,
    text: String,
    layer: String,
    where: String,
    rule: PenpotTextRule,
    component: String?,
    role: PenpotTextRole,
    values: Map<String, String> = emptyMap(),
): String {
    if (generator.strings == null) return placeholder(leaf)
    val source: PenpotTextSource =
        // The buttons of the notice of a screen under construction are fixed, as the rest
        if (drawsNotice && text.any(Char::isLetter)) PenpotTextSource.Fixed
        else rule.source(text, role)
    when (source) {
        PenpotTextSource.Data -> {
            if (rule.isUnsaidOfList(text, role)) {
                generator.strings.listed(component ?: name, layer, text)
            }
            if (rule.isNumber) return numberCode(leaf, text, where)
            return placeholder(translatedExample(leaf, text, layer, component))
        }
        PenpotTextSource.Undecided -> {
            generator.strings.undecided(label, where, text)
            generator.mismatches +=
                PenpotScreenViolation(
                    label,
                    PenpotScreenRule.Texts,
                    "$where says `${text.replace("\n", " ")}`, and nothing says if it is fixed or data: say it in its `text`",
                    leaf.path + layer,
                )
            return placeholder(translatedExample(leaf, text, layer, component))
        }
        PenpotTextSource.Fixed,
        PenpotTextSource.Option -> Unit
    }
    if (!rule.isSaid && role == PenpotTextRole.Text && !drawsNotice) {
        generator.strings.unsaid(component, layer, label, where, text)
    }
    val form: PenpotStringForm? = rule.form
    // The items of a list repeat their layers, so only their texts tell them apart
    val isShared: Boolean =
        literal > 0 || rule.inList || (component != null && PenpotStringKeys.isShared(text))
    val use =
        PenpotStrings.Use(
            screen = name,
            path = leaf.path,
            layer = layer,
            component = component,
            text = text,
            form = form,
            key = rule.key,
            naming =
                when {
                    form != null && rule.sayingMain != null -> PenpotStrings.Naming.Component
                    form != null -> PenpotStrings.Naming.Layer
                    drawsNotice && !rule.inList && !PenpotStringKeys.isShared(text) ->
                        PenpotStrings.Naming.Component
                    isShared && PenpotStringKeys.ofText(text).isNotEmpty() ->
                        PenpotStrings.Naming.Shared
                    else -> PenpotStrings.Naming.Layer
                },
        )
    val isOption: Boolean = source == PenpotTextSource.Option
    val data: Map<String, String> =
        form?.names.orEmpty().associateWith { part ->
            val value: String = values.getValue(part)
            val isNumber: Boolean = part in form?.numbers.orEmpty()
            val sample: String =
                if (isNumber) wholeNumber(value, "$where says `$text`, whose number `$part`")
                else generator.literal(value)
            if (isOption) sample
            else
                placeholder(
                    ScreenLeaf(
                        path = leaf.path,
                        local = "${leaf.local} $part".toCamelName(),
                        type = if (isNumber) "Int" else "String",
                        sample = sample,
                        doc = "the `$part` of $where, as `$value` in `$text`.",
                    )
                )
        }
    val quantity: String? = form?.quantity?.let(data::get)
    val code: String = generator.strings.code(use, listOfNotNull(quantity) + data.values)
    // The app chooses the string, so the one of the design is only of the sample
    return if (isOption) placeholder(leaf.withSample(code)) else code
}

/** The code of a [text] that is a number that the app gives, whose parameter is an `Int`. */
private fun PenpotScreenWriter.numberCode(leaf: ScreenLeaf, text: String, where: String): String {
    val sample: String = wholeNumber(text, "$where is a number, and its text")
    // The items of a list have the ones of the design
    if (literal > 0) return generator.literal(sample)
    return "${placeholder(leaf.asNumber(sample))}.toString()"
}

/** The number of [value] in the code. One that isn't whole is a fault of [what]. */
private fun PenpotScreenWriter.wholeNumber(value: String, what: String): String {
    if (PenpotStrings.isNumber(value.trim())) return value.trim().toInt().toString()
    problem(
        PenpotScreenRule.Texts,
        "$what is `$value`: write a whole number, or say that it is words",
    )
    return "0"
}
