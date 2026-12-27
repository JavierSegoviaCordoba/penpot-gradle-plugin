package com.javiersc.penpot.gradle.plugin.internal

/**
 * What a mark is called in Penpot Blueprint, where a person says it, for the messages of the build:
 * `room.lines: 2` for `@lines: 2`.
 */
internal fun PenpotMarks.Companion.said(key: String, value: String? = null): String {
    val text: String? = value?.takeIf(String::isNotEmpty)
    fun part(name: String): String = if (text == null) name else "$name: $text"
    return when (key) {
        Codegen -> "custom"
        Clickable -> if (text == null) "click" else "click.as: $text"
        NotClickable -> if (text == null) "click: null" else "click: null` in `$text"
        TextField -> if (text == null) "field" else "field.type: ${text.fieldType()}"
        Enter -> part("keyboard.enter")
        Focus -> "keyboard.startsHere"
        NotFocusable -> if (text == null) "keyboard.tabSkips" else "keyboard.tabSkips` in `$text"
        SelectOnFocus -> "field.selectAll"
        Key -> part("keyboard.keys")
        Focused -> part("field.focusedVariant")
        Error -> part("field.error")
        Material -> "native: material"
        ShadowFromImage -> "effects.glow: shadow"
        Glow -> part("effects.glow")
        Scroll -> part("scroll")
        Lines -> part("room.lines")
        Shrink -> if (text == null) "room.tooLong: shrink" else "room.smallest: $text"
        Collapse -> if (text == null) "room.tooLong: icon" else "room.tooLong: icon` in `$text"
        Calendar -> part("calendar.view")
        Scaled -> part("responsive.variant")
        Spin -> "effects.spins"
        UnderConstruction -> "screen.underConstruction"
        Title -> part("screen.title")
        Navigate -> part("click")
        State -> part("screen.state")
        External -> part("click.outside")
        Missing -> part("click.missing")
        Action -> part("click.action")
        Entry -> part("screen.outside")
        AccessibleName -> part("accessibleName")
        Data -> if (text == null) "text: data" else "text: data` in `$text"
        Text -> if (text == null) "text: fixed" else "text.key: $text"
        Plural -> part("text")
        PenpotScreenReferences.StatusBarMark -> "systemBar: status"
        PenpotScreenReferences.NavigationBarMark -> "systemBar: navigation"
        PenpotScreenReferences.BarInsetMark -> "systemBar: pinned"
        // The navigation, which has the same name, and what a project draws by hand
        else -> if (key in PenpotMarkSets.Keys) part(key) else "custom: $key"
    }
}

/** The [mark] as it is written for the generation, in the words of Penpot Blueprint. */
internal fun PenpotMarks.Companion.said(mark: String): String =
    said(
        key = mark.removePrefix(Sign).substringBefore(":").trim().lowercase(),
        value = mark.substringAfter(":", missingDelimiterValue = "").trim(),
    )

private fun String.fieldType(): String =
    if (this == PenpotTextField.Multiline.value) "lines" else this
