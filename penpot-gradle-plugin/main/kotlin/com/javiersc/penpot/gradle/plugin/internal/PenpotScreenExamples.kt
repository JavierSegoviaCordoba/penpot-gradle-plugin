package com.javiersc.penpot.gradle.plugin.internal

/**
 * The [leaf] of a [text] that the app puts, whose example in the samples is a string if Blueprint
 * has these same words in other languages: the sample of a screen is then drawn in the language of
 * the device, as the screen. Without that string, the example is what the design says.
 */
internal fun PenpotScreenWriter.translatedExample(
    leaf: ScreenLeaf,
    text: String,
    layer: String,
    component: String?,
): ScreenLeaf = exampleCode(text, leaf.path, layer, component)?.let(leaf::withSample) ?: leaf

/** The code of a [text] of the samples of a calendar, which its [layer] draws. */
internal fun PenpotScreenWriter.exampleOrLiteral(
    text: String,
    path: List<String>,
    layer: String,
): String = exampleCode(text, path, layer, component = null) ?: generator.literal(text)

private fun PenpotScreenWriter.exampleCode(
    text: String,
    path: List<String>,
    layer: String,
    component: String?,
): String? {
    val strings: PenpotStrings = generator.strings ?: return null
    val key: String = strings.exampleKey(text) ?: return null
    val use =
        PenpotStrings.Use(
            screen = name,
            path = path,
            layer = layer,
            component = component,
            text = text,
            form = null,
            key = key,
            naming = PenpotStrings.Naming.Shared,
        )
    return strings.code(use, arguments = emptyList())
}

/**
 * The code of a [function] of the samples that isn't composable, as the title of each month, with
 * its strings read before it: `listOf(penpotString(…)).let { texts -> { month -> texts[0] } }`.
 */
internal fun withStringsOutside(function: String): String {
    val calls: List<String> =
        PenpotStrings.PlainCall.findAll(function).map { it.value }.distinct().toList()
    if (calls.isEmpty()) return function
    val body: String =
        PenpotStrings.PlainCall.replace(function) { "texts[${calls.indexOf(it.value)}]" }
    return "listOf(${calls.joinToString()}).let { texts -> $body }"
}
