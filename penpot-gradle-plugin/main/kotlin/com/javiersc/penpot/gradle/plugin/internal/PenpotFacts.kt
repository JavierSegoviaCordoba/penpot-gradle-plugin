package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * [All][all] that Penpot Blueprint says of a component, of a layer or of the board of a screen. The
 * layers of the design have them as data, next to their name: see [JsonObject.facts].
 */
internal data class PenpotFacts(val all: List<PenpotFact> = emptyList()) {

    constructor(vararg facts: PenpotFact) : this(facts.toList())

    val isEmpty: Boolean
        get() = all.isEmpty()

    /** The name of what is written by hand in its place. */
    val custom: String?
        get() = find<PenpotFact.Custom>()?.name

    /** It is written by hand, so it isn't generated, and a copy of it in a component is a slot. */
    val isCustom: Boolean
        get() = custom != null

    val clickable: PenpotClickable?
        get() = find<PenpotFact.Click>()?.role

    val isNotClicked: Boolean
        get() = PenpotFact.NotClicked in all

    /** The names of its copies that aren't clicked. */
    val notClicked: List<String>
        get() = all.filterIsInstance<PenpotFact.LayerNotClicked>().map { it.layer }

    val textField: PenpotTextField?
        get() = find<PenpotFact.Field>()?.field

    val focused: PenpotFact.Focused?
        get() = find()

    val progress: PenpotFact.Progress?
        get() = find()

    val variants: PenpotFact.Variants?
        get() = find()

    val error: PenpotFact.Error?
        get() = find()

    val selectsAll: Boolean
        get() = PenpotFact.SelectsAll in all

    val enter: PenpotEnter?
        get() = find<PenpotFact.Enter>()?.enter

    val startsFocus: Boolean
        get() = PenpotFact.StartsFocus in all

    /** The names of the layers that the focus skips. */
    val focusSkips: List<String>
        get() = all.filterIsInstance<PenpotFact.FocusSkips>().map { it.layer }

    val keys: List<PenpotKeyBinding>
        get() = all.filterIsInstance<PenpotFact.Key>().map { it.binding }

    val material: PenpotMaterial3Component?
        get() = find<PenpotFact.Official>()?.component

    val hasShadowOfPicture: Boolean
        get() = PenpotFact.ShadowOfPicture in all

    val glow: PenpotGlow?
        get() = find<PenpotFact.Glow>()?.glow

    val pictureHover: List<PenpotPictureHover>
        get() = find<PenpotFact.Hover>()?.hover.orEmpty()

    val spins: Boolean
        get() = PenpotFact.Spins in all

    val scrolls: Boolean
        get() = PenpotFact.Scrolls in all

    val calendar: PenpotCalendarView?
        get() = find<PenpotFact.Calendar>()?.view

    val scaled: PenpotStateVariant?
        get() = find<PenpotFact.Scaled>()?.variant

    /** The most lines of its texts. */
    val lines: List<PenpotFact.Lines>
        get() = all.filterIsInstance<PenpotFact.Lines>()

    /** The typography token whose size is the smallest one of a text that gets smaller. */
    val smallest: String?
        get() = find<PenpotFact.Shrinks>()?.smallest

    /** The text that it hides where its row has no room for it. */
    val collapses: String?
        get() = find<PenpotFact.Collapses>()?.layer

    val text: PenpotTextChoice?
        get() = find<PenpotFact.Text>()?.choice

    val isNavigation: Boolean
        get() = PenpotFact.Navigation in all

    val isNotice: Boolean
        get() = PenpotFact.Notice in all

    val systemBar: PenpotSystemBar?
        get() = find<PenpotFact.SystemBar>()?.bar

    val accessibleName: String?
        get() = find<PenpotFact.AccessibleName>()?.words

    /** Where a click on it goes: when it leaves the app, the screen that it comes back to too. */
    val destinations: List<PenpotDestination>
        get() = all.filterIsInstance<PenpotDestination>()

    val isUnderConstruction: Boolean
        get() = PenpotScreenFact.UnderConstruction in all

    val title: PenpotScreenFact.Title?
        get() = find()

    val opener: PenpotScreenFact.OpenedFromOutside?
        get() = find()

    val state: PenpotScreenFact.State?
        get() = find()

    /** If a screen under construction draws it: a menu, a bar, or the space of one. */
    val isNavigationOfScreen: Boolean
        get() =
            isNavigation ||
                systemBar == PenpotSystemBar.Status ||
                systemBar == PenpotSystemBar.Navigation

    /** These facts, and the ones of [others] about anything else, as what a component says. */
    fun over(others: PenpotFacts): PenpotFacts {
        if (isEmpty) return others
        if (others.isEmpty) return this
        val subjects: Set<Any> = all.map { it.subject }.toSet()
        return PenpotFacts(all + others.all.filter { it.subject !in subjects })
    }

    fun without(isLeftOut: (PenpotFact) -> Boolean): PenpotFacts =
        if (all.none(isLeftOut)) this else PenpotFacts(all.filterNot(isLeftOut))

    /** The facts but where a click goes, which the layers of the screens have as their links. */
    fun withoutDestinations(): PenpotFacts = without { it is PenpotDestination }

    /** The facts as the JSON of the design has them, or null if there is none. */
    fun json(): JsonElement? = if (isEmpty) null else Json.encodeToJsonElement(Serializer, all)

    private inline fun <reified T : PenpotFact> find(): T? = all.firstNotNullOfOrNull { it as? T }

    companion object {
        /** The key of the JSON of a component or of a layer with its facts. */
        const val Key: String = "facts"

        /** The key of a text of a copy with what its component says of it. */
        const val OfMainKey: String = "mainFacts"

        val None: PenpotFacts = PenpotFacts(emptyList())

        /** Only one, as making it again for each layer takes longer than reading the facts. */
        private val Serializer: KSerializer<List<PenpotFact>> =
            ListSerializer(PenpotFact.serializer())

        /** The facts that [json] has: see [PenpotFacts.json]. */
        fun of(json: JsonElement): PenpotFacts =
            PenpotFacts(Json.decodeFromJsonElement(Serializer, json))
    }
}

/** What Penpot Blueprint says of this layer or component of the design. */
internal val JsonObject.facts: PenpotFacts
    get() = facts(PenpotFacts.Key)

internal fun JsonObject.facts(key: String): PenpotFacts =
    get(key)?.let(PenpotFacts::of) ?: PenpotFacts.None
