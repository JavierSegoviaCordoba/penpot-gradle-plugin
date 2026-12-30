package com.javiersc.penpot.gradle.plugin.internal

/** The code of the samples of the screens, which is in a file for each one and the common one. */
internal fun PenpotGeneratedScreens.samples(): String =
    files
        .filterKeys { it.endsWith("Sample.kt") || it == "PenpotScreenSamples.kt" }
        .values
        .joinToString("\n")

/** The screens file of a test, written with a line for each layer. */
internal object ScreenFixture {

    val Tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
            "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "40" } }
          }
        }
        """

    /** The documentation of the parameters, which says nothing to the generator. */
    const val Doc: String = "what it is, which only people read."

    fun parameter(
        name: String,
        type: String,
        content: PenpotParameterContent,
        hasDefault: Boolean = false,
        kind: PenpotComponentParameter.Kind = PenpotComponentParameter.Kind.Value,
    ): PenpotComponentParameter =
        PenpotComponentParameter(
            name = name,
            type = type,
            kind = kind,
            content = content,
            doc = Doc,
            hasDefault = hasDefault,
        )

    fun api(
        name: String,
        vararg parameters: PenpotComponentParameter,
        annotation: String? = null,
    ): Pair<String, PenpotComponentApi> =
        name to
            PenpotComponentApi(
                penpotName = name,
                function = name.substringAfter("/ ").toPascalName(),
                marks = PenpotMarks(annotation),
                typeParameters = emptyList(),
                parameters = parameters.toList(),
                iconFunction = "SampleIcon",
                itemIcons = emptyMap(),
                variants = emptyMap(),
            )

    fun text(name: String, text: String, more: String = ""): String =
        """{ "name": "$name", "type": "text", "text": "$text" $more }"""

    /** The click of the prototype that goes to [screen]. */
    fun link(screen: String): String =
        """, "interactions": [{ "action": "navigate", "screen": "$screen" }]"""

    fun copy(
        name: String,
        component: String,
        vararg layers: String,
        more: String = "",
        annotation: String? = null,
    ): String =
        """
        {
          "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": {
            "component": "$component", "group": "${component.substringBefore(" /")}"
            ${annotation?.let { """, "annotation": "$it"""" }.orEmpty()}
          },
          "children": [${layers.joinToString()}] $more
        }
        """

    fun row(name: String, vararg layers: String, more: String = ""): String =
        """
        {
          "name": "$name", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "children": [${layers.joinToString()}] $more
        }
        """

    fun screen(
        name: String,
        width: String,
        vararg layers: String,
        layout: String = "flex",
    ): String =
        """
        {
          "screen": "$name", "width": "$width",
          "root": {
            "name": "$name [$width]", "type": "frame", "layout": "$layout", "layoutFlexDir": "column",
            "children": [${layers.joinToString()}]
          }
        }
        """

    /** A screen with the same [layers] in both widths. */
    fun screens(name: String, vararg layers: String): String =
        listOf("narrow", "wide").joinToString { screen(name, it, *layers) }

    fun generate(
        screens: String,
        vararg apis: Pair<String, PenpotComponentApi>,
        failed: Set<String> = emptySet(),
    ): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screensJson = """{ "screens": [$screens], "components": {}, "images": {} }""",
                tokensJson = Tokens,
                apis = mapOf(*apis),
                packageName = "com.example.design",
                themeName = "Sample",
                failed = failed,
            )
            .generate()
}

/**
 * The violations of the rules of drawing a screen, without the ones of its navigation: the screens
 * of most tests are a part of a design, so no click opens them, and the clicks of their buttons
 * have no link. Those rules have their own tests.
 */
internal val PenpotGeneratedScreens.drawingViolations: List<PenpotScreenViolation>
    get() = violations.filter { it.rule != PenpotScreenRule.Navigation }

/** The violations of a generation of components, named as the ones of the screens. */
internal val PenpotGeneratedComponents.drawingViolations: List<PenpotComponentViolation>
    get() = violations
