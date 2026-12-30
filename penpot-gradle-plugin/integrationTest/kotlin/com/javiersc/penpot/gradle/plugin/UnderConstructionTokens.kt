package com.javiersc.penpot.gradle.plugin

/** The tokens of the design system of [UnderConstructionFiles]. */
internal val UnderConstructionTokens: String = run {
    fun token(name: String, type: String, value: String): String =
        """"$name": {"${'$'}type": "$type", "${'$'}value": $value}"""
    fun typography(size: String): String =
        """{"fontFamilies": ["Roboto"], "fontSizes": "$size", "fontWeights": "500",
        "lineHeights": "1.2"}"""
    """{"base": {
        "color": {${token("ink", "color", "\"#1c2b33\"")}, ${token("surface", "color", "\"#ffffff\"")}},
        "radius": {${token("lg", "borderRadius", "\"24\"")}},
        "opacity": {${token("glow", "opacity", "\"0.5\"")}},
        "size": {${token("sidebar", "sizing", "\"240\"")}, ${token("panel", "sizing", "\"400\"")},
        "art": {${token("page", "sizing", "\"560\"")}, ${token("dialog", "sizing", "\"440\"")}}},
        "space": {${token("sm", "spacing", "\"12\"")}, ${token("md", "spacing", "\"16\"")}},
        "type": {${token("body", "typography", typography("16"))},
        ${token("title", "typography", typography("32"))}},
        "breakpoint": {${token("wide", "sizing", "\"840\"")}}
        }, "${'$'}themes": [{"name": "Light", "group": "Mode", "selectedTokenSets": {"base": "enabled"}}],
        "${'$'}metadata": {"tokenSetOrder": ["base"]}}"""
}
