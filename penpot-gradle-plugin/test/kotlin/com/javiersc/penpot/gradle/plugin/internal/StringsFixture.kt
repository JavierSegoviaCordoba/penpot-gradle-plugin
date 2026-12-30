package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.nulls.shouldNotBeNull

/** The screens with texts of [PenpotStringsTest]. */
internal object StringsFixture {

    val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } },
            "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1c2b33" } },
            "type": { "body": { "${'$'}type": "typography", "${'$'}value": { "fontSizes": "16" } } }
          }
        }
        """

    fun parameter(
        name: String,
        content: PenpotParameterContent = PenpotParameterContent.Text(name),
    ) =
        PenpotComponentParameter(
            name = name,
            type = "String",
            kind = PenpotComponentParameter.Kind.Value,
            content = content,
            doc = ScreenFixture.Doc,
            hasDefault = false,
        )

    val button =
        PenpotComponentApi(
            penpotName = "Actions / button",
            function = "Button",
            typeParameters = emptyList(),
            parameters = listOf(parameter("label")),
            iconFunction = "SampleIcon",
            itemIcons = emptyMap(),
            variants = emptyMap(),
        )

    val apis: Map<String, PenpotComponentApi> =
        mapOf(
            "Actions / button" to button,
            "Status / chip" to button.copy(penpotName = "Status / chip", function = "Chip"),
        )

    /** A copy of [component] named [name], with the text [label], and what is said of it. */
    fun copy(
        name: String,
        label: String,
        component: String = "Actions / button",
        /** What its main says of the text. */
        mainSays: PenpotFact? = null,
        says: PenpotFact? = null,
    ): String =
        """
        {
          "name": "$name", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "copy": { "component": "$component", "group": "${component.substringBefore(" ")}" },
          "children": [{
            "name": "label", "type": "text", "text": "$label",
            ${says(*listOfNotNull(says).toTypedArray())},
            ${mainSays(*listOfNotNull(mainSays).toTypedArray())}
          }]
        }
        """

    fun text(name: String, text: String, says: PenpotFact? = null): String =
        """
        {
          "name": "$name", "type": "text", "text": "$text", "growType": "auto-width",
          ${says(*listOfNotNull(says).toTypedArray())},
          "appliedTokens": { "typography": "type.body", "fill": "color.ink" }
        }
        """

    /** The narrow and the wide board of [screen]. */
    fun screen(screen: String, vararg layers: String): List<String> =
        listOf("narrow", "wide").map { width ->
            """
            {
              "screen": "$screen", "width": "$width",
              "root": {
                "name": "$screen [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                "children": [${layers.joinToString()}]
              }
            }
            """
        }

    val resources = PenpotResources("com.example.resources", "Res")

    fun generate(
        vararg screens: List<String>,
        resources: PenpotResources? = this.resources,
    ): PenpotGeneratedScreens =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${screens.toList().flatten().joinToString()}], "components": {}, "images": {} }"""
                    ),
                tokensJson = tokens,
                apis = apis,
                packageName = "com.example.design",
                themeName = "Sample",
                stringResources = resources,
            )
            .generate()

    val PenpotGeneratedScreens.messages: List<String>
        get() = drawingViolations.map { it.toString() }.distinct()

    /** The texts of the strings, by key. */
    val PenpotGeneratedScreens.texts: Map<String, String>
        get() = strings.shouldNotBeNull().entries.associate { it.key to it.text }

    /** A list of the [rows]. */
    fun list(vararg rows: String): String =
        """
        {
          "name": "rows[]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
          "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
          "children": [${rows.joinToString()}]
        }
        """

    /** A button with an icon, called on a click. */
    val clickedButton: PenpotComponentApi =
        button.copy(
            parameters =
                listOf(
                    parameter("label"),
                    PenpotComponentParameter(
                        name = "icon",
                        type = "SampleIconVector?",
                        kind = PenpotComponentParameter.Kind.OptionalLayer,
                        content = PenpotParameterContent.Icon("icon"),
                        doc = "the icon of `icon`, or null without it.",
                        hasDefault = true,
                    ),
                    PenpotComponentParameter(
                        name = "onClick",
                        type = "() -> Unit",
                        kind = PenpotComponentParameter.Kind.Click,
                        content = PenpotParameterContent.Callback,
                        doc = "called on a click.",
                        hasDefault = false,
                    ),
                )
        )

    /** The title of a section with the button of its `action`, as a slot. */
    val sectionTitle: PenpotComponentApi =
        button.copy(
            penpotName = "Titles / section-title",
            function = "SectionTitle",
            parameters =
                listOf(
                    parameter("title"),
                    PenpotComponentParameter(
                        name = "action",
                        type = "(@Composable () -> Unit)?",
                        kind = PenpotComponentParameter.Kind.OptionalSlot,
                        content = PenpotParameterContent.Slot("action", takes = emptyList()),
                        doc = "the content of `action`, a copy of `Actions / button`.",
                        hasDefault = true,
                    ),
                ),
        )

    /** A board named [name] with a copy of the title of a section, `head`. */
    fun section(
        name: String,
        action: String,
        icon: String? = null,
        link: String? = null,
        says: PenpotFacts = PenpotFacts.None,
        hidden: Boolean = false,
        copy: String = "head",
    ): String {
        val iconCopy: String =
            icon
                ?.let {
                    """, {
                      "name": "icon", "type": "frame",
                      "copy": { "component": "Icons / icon", "group": "Icons", "properties": { "name": "$it" } }
                    }"""
                }
                .orEmpty()
        val interactions: String =
            link?.let { """{ "action": "navigate", "screen": "$it" }""" }.orEmpty()
        return """
            {
              "name": "$name", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "children": [{
                "name": "$copy", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "copy": { "component": "Titles / section-title", "group": "Titles" },
                "children": [{ "name": "title", "type": "text", "text": "Section" }, {
                  "name": "action", "type": "frame", "hidden": $hidden, ${says(says)},
                  "interactions": [$interactions],
                  "copy": { "component": "Actions / button", "group": "Actions" },
                  "children": [{ "name": "label", "type": "text", "text": "$action" }$iconCopy]
                }]
              }]
            }
            """
    }

    fun clicked(
        vararg layers: String,
        buttonApi: PenpotComponentApi = clickedButton,
    ): List<String> =
        PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${(screen("Home", *layers) + screen("Trips") + screen("Notes")).joinToString()}], "components": {}, "images": {} }"""
                    ),
                tokensJson = tokens,
                apis =
                    mapOf(
                        "Actions / button" to buttonApi,
                        "Titles / section-title" to sectionTitle,
                    ),
                packageName = "com.example.design",
                themeName = "Sample",
                stringResources = resources,
            )
            .generate()
            .let { generated -> generated.drawingViolations + generated.mismatches }
            .filter { it.screen == "Home [wide]" }
            .map { "${it.rule}: ${it.message}" }
}
