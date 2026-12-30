package com.javiersc.penpot.gradle.plugin.internal

/** The rules a Penpot screen must follow to be generated. */
internal enum class PenpotScreenRule(val description: String) {
    Boards("a screen has one board for each width, with its name and its title"),
    Layout("layers are in a layout, or pinned at an edge or at the center"),
    Sizes("fixed sizes must be fill, hug or a sizing token"),
    Tokens("values must be bound to tokens of the design system"),
    Copies("copies are of a component of the library, with its last changes"),
    Overrides("copies can't override the style of their component"),
    Marks("what Penpot Blueprint says of a layer can be generated"),
    Links("the links of the prototype go to a screen, the same in every width"),
    Navigation("every click goes to a screen or says why not, and every screen can be opened"),
    Texts("a text is fixed or data, and the same one in every place of its key"),
    Names("the names that the parameters come from tell the layers apart"),
    Calendars("a calendar draws the days of a month or of a year, in order"),
    Components("what a screen paints is a component, and its own boards only place them"),
    Unsupported("not supported in a screen"),
}

/** A Penpot screen that can't be generated as it is: [message] says where and how to fix it. */
internal data class PenpotScreenViolation(
    val screen: String,
    val rule: PenpotScreenRule,
    val message: String,
    /** The names of the layers down to the one that breaks the rule, empty for the board. */
    val layer: List<String> = emptyList(),
    /** The component whose own violations are the cause of this one, null for a real one. */
    val cause: String? = null,
) {
    override fun toString(): String = "$screen: $message"

    companion object {

        /** The [screen] of what is wrong for all of them, as a token that isn't in the design. */
        const val Everywhere: String = "Screens"
    }
}

internal class PenpotGeneratedScreens(
    val files: Map<String, String>,
    /** The generated screens, by Penpot name, with the widths they have. */
    val generated: Map<String, List<String>>,
    val violations: List<PenpotScreenViolation>,
    val warnings: List<String>,
    /** The values that the design doesn't give, so their screens have no sample. */
    val lacks: List<String>,
    /** The links of the prototype of the design, as `Log in: `submit` → Home`. */
    val links: List<String> = emptyList(),
    /** The clicks of the screens that the prototype doesn't link anywhere, which stay callbacks. */
    val unlinked: List<String> = emptyList(),
    /** The generated boards marked with `@under-construction`, as `Home [wide]`. */
    val underConstruction: List<String> = emptyList(),
    /** The strings of the screens, null if their texts are parameters. */
    val strings: PenpotGeneratedStrings? = null,
    /**
     * What the code of the screens doesn't have as the design although it is generated, as the
     * style that a copy changes or a link that goes nowhere: only the check of the design fails.
     */
    val mismatches: List<PenpotScreenViolation> = emptyList(),
    /** The boards with a box in the place of a layer with a fault, as `Home [wide]`. */
    val faulty: List<String> = emptyList(),
    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    val notes: Map<String, List<String>> = emptyMap(),
    /** What the copies change by hand of their components: see [PenpotHandChanges]. */
    val changedByHand: List<PenpotHandChanges.Group> = emptyList(),
    /**
     * The screens that the clicks say are not drawn yet, each one once: see [PenpotMissingScreen].
     */
    val missing: List<PenpotMissingScreen> = emptyList(),
    /** The clicks that leave the app and do not come back, which only inform. */
    val leaving: List<String> = emptyList(),
    /** The groups of tabs without a link nor mark in any of them, taken as options. */
    val tabChoices: List<String> = emptyList(),
    /** The states that no click opens, which only inform. */
    val closedStates: List<String> = emptyList(),
    /**
     * What the screens draw by hand and has to be a component. It is generated, so it can be used
     * and compared with its design, and it fails as the [violations] do.
     */
    val loose: List<PenpotScreenViolation> = emptyList(),
) {
    /** Everything that `strict` fails with. */
    val faults: List<PenpotScreenViolation>
        get() = violations + loose

    companion object {
        /** The end of the [lacks] of a copy of a component that the project writes. */
        const val HandWritten: String = "which is written by hand"
    }
}

/**
 * A screen that clicks ask for and the design does not have yet, from `@missing: Account ·
 * Language`: the [name], or null for the clicks that do not say it, and the [clicks] that ask for
 * it, as `Home: `settings › language``.
 */
internal data class PenpotMissingScreen(val name: String?, val clicks: List<String>)

/** The sides of the padding of a board, by their keys in Penpot. */
internal val ScreenPaddingSides: Map<String, String> =
    mapOf("p1" to "top", "p2" to "end", "p3" to "bottom", "p4" to "start")
