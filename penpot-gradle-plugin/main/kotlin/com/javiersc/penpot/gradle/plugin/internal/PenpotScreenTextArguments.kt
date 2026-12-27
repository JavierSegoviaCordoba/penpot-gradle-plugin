package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The example of an empty field. */
internal fun PenpotScreenWriter.placeholderArgument(
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    layer: JsonObject?,
    where: String,
): String? {
    // A field with a value hides its example, which is drawn once it is empty.
    // Only spaces are no example: Penpot has no empty texts
    val example: String? = layer?.string("text")
    val main: String? = main(api, parameter.layer!!)?.string("text")
    return when {
        parameter.isNullable && example.isNullOrBlank() ->
            if (parameter.hasDefault) null else "null"
        example == null && main == null -> {
            problem(
                PenpotScreenRule.Copies,
                "$where has no text `${parameter.layer}`",
            )
            null
        }
        else -> {
            val text: String = (example ?: main).orEmpty()
            textCode(
                ScreenLeaf(
                    path,
                    parameter.name,
                    parameter.type.removeSuffix("?"),
                    generator.literal(text),
                    parameter.imports,
                ),
                text,
                layer.takeIf { example != null } ?: main(api, parameter.layer),
                api.penpotName,
                PenpotTextRole.Placeholder,
            )
        }
    }
}

/** A text of the copy, or the value of a field. */
internal fun PenpotScreenWriter.textArgument(
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    layer: JsonObject?,
    where: String,
): String? {
    val text: String? = layer?.string("text") ?: main(api, parameter.layer!!)?.string("text")
    return when {
        layer == null && parameter.hasDefault -> null
        // It is the example of the error, which goes in its own parameter
        parameter.hasDefault && isErrorText(api, copy, parameter) -> null
        text == null -> {
            problem(
                PenpotScreenRule.Copies,
                "$where has no text `${parameter.layer}`",
            )
            null
        }
        // The copy hides it, so the screen doesn't draw it
        layer?.flag("hidden") == true && parameter.isNullable ->
            if (parameter.hasDefault) null else "null"
        // A field that hides its value is empty, and draws its placeholder, as one
        // whose value is only spaces: Penpot has no empty texts
        parameter.content == PenpotComponentParameter.Content.FieldText &&
            (layer?.flag("hidden") == true || text.isBlank()) ->
            placeholder(
                ScreenLeaf(
                    path,
                    parameter.name,
                    parameter.type,
                    generator.literal(""),
                    parameter.imports,
                )
            )
        // The variant of the copy hides it too, so nobody sees what it says
        layer?.flag("hidden") == true && !variantDraws(api, copy, parameter.layer!!) ->
            generator.literal("")
        layer?.flag("hidden") == true ->
            problem(
                    PenpotScreenRule.Copies,
                    "$where hides `${parameter.layer}`, which `${api.penpotName}` always draws: show it",
                )
                .let { null }
        else ->
            textCode(
                ScreenLeaf(
                    path,
                    parameter.name,
                    parameter.type,
                    generator.literal(text),
                    parameter.imports,
                ),
                text,
                layer?.takeIf { "text" in it } ?: main(api, parameter.layer!!),
                api.penpotName,
                if (parameter.content == PenpotComponentParameter.Content.FieldText)
                    PenpotTextRole.Field
                else PenpotTextRole.Text,
            )
    }
}

/** The words of a value in the style of the ones with that name. */
internal fun PenpotScreenWriter.styledTextsArgument(
    parameter: PenpotComponentParameter,
    path: List<String>,
    layer: JsonObject?,
): String? {
    // The words of the value in the style of the ones with that name
    val part: String? = PenpotStyledValues.PartDoc.find(parameter.doc)?.groupValues?.get(1)
    val words: List<String> =
        layer
            ?.objects(PenpotStyledValues.Parts)
            .orEmpty()
            .filter { it.string("name")?.trim() == part }
            .mapNotNull { it.string("text")?.trim() }
            .filter(String::isNotEmpty)
            .distinct()
    return if (words.isEmpty()) null
    else
        placeholder(
            ScreenLeaf(
                path,
                parameter.name,
                parameter.type,
                words.joinToString(prefix = "listOf(", postfix = ")") {
                    generator.literal(it)
                },
                parameter.imports,
            )
        )
}

/** The characters of a code, out of the cursor. */
internal fun PenpotScreenWriter.codeArgument(
    node: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    where: String,
): String? {
    // The characters of the filled cells of the design, out of the cursor
    val cell: String? =
        api.parameters.firstOrNull { it.content == PenpotComponentParameter.Content.Cell }?.layer
    val digits: String? =
        cell
            ?.let { cells(node, it) }
            // The filled cells come first: the active one, with the cursor,
            // and the empty ones, blank in the design, aren't written
            ?.map { text(it).orEmpty().trim() }
            ?.takeWhile { it.isNotEmpty() && it != CursorText }
            ?.joinToString("")
    return if (digits == null) {
        lacks += "$label: $where: `${parameter.name}: ${parameter.type}` of `${api.penpotName}`"
        placeholder(ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports))
    } else
        placeholder(
            ScreenLeaf(
                path,
                parameter.name,
                parameter.type,
                generator.literal(digits),
                parameter.imports,
            )
        )
}

/** If the design shows a password. */
internal fun PenpotScreenWriter.passwordShownArgument(
    node: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    where: String,
): String? {
    // The design hides a password with bullets
    val password: String? =
        texts(node).firstOrNull {
            it.isNotEmpty() && it.all { c -> c in PasswordBullets }
        }
    val shown: String = if (password != null) "false" else "true"
    return if (texts(node).none { it.isNotEmpty() }) {
        lacks += "$label: $where: `${parameter.name}: ${parameter.type}` of `${api.penpotName}`"
        placeholder(ScreenLeaf(path, parameter.name, parameter.type, null, parameter.imports))
    } else placeholder(ScreenLeaf(path, parameter.name, parameter.type, shown, parameter.imports))
}

/** The message of the error of a field. */
internal fun PenpotScreenWriter.errorArgument(
    copy: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    layer: JsonObject?,
): String? {
    // Every field of a screen can have an error, which the design gives to some
    val message: String? =
        if (!hasError(api, copy)) null else (layer ?: main(api, parameter.layer!!))?.string("text")
    val leaf =
        ScreenLeaf(
            path,
            parameter.name,
            parameter.type,
            message?.let(generator::literal) ?: "null",
            parameter.imports,
            doc =
                "the message of the error of `${path.joinToString(" › ")}`, or " +
                    "null without one.",
        )
    return if (message == null) placeholder(leaf)
    else
        textCode(
            leaf,
            message,
            layer ?: main(api, parameter.layer!!),
            api.penpotName,
            PenpotTextRole.Error,
        )
}
