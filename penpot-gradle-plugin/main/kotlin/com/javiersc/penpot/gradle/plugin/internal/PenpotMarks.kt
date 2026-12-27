package com.javiersc.penpot.gradle.plugin.internal

/**
 * The marks of a Penpot component, which say what its layers can't, in the annotation of its main,
 * where each one is a line that starts with `@`, or in the layer name of a copy, after its name,
 * where they say what only that copy is ([PenpotCopyMarks]). Both are read with the same rules:
 * - `@codegen: skip`: it is not generated. Only on a main.
 * - `@clickable`, or `@clickable: button`, with a value of [PenpotClickable]: it is clicked whole.
 * - `@not-clickable: <layer>`: the copy with that name, of a clickable component, isn't clicked.
 *   Only on a main. In the name of a copy of a screen, `@not-clickable` says it of that copy.
 * - `@text-field`, or `@text-field: search`, with a value of [PenpotTextField]: its text is edited.
 * - `@enter: next` or `@enter: submit`, with a value of [PenpotEnter]: what Enter does in a text
 *   field; on a `@clickable: button`, `@enter: submit` says that Enter clicks it.
 * - `@focus: start`, with a value of [PenpotFocus]: it has the focus when its screen opens.
 * - `@not-focusable: <layer>`: the copy or the clicked layer with that name is clicked, but the
 *   focus of the keyboard skips it.
 *
 * - `@select-on-focus`: its text field selects all of its text when it gets the focus.
 * - `@focused`, or `@focused: motion.fast`: its variant `state=focused` is what its text field
 *   draws while it has the focus, and the number token says how many milliseconds the change takes.
 *   `@focused: state = typing` says another variant, and `@focused: state = typing | motion.fast`
 *   says both. Only on a main.
 * - `@error: <text>`: its variant `state=error` is what its text field draws with an error, whose
 *   message is that text. `@error: <text> | state = wrong` says another variant. Only on a main.
 * - `@key: arrow-up = increment`, a [PenpotKey] and a [PenpotKeyAction]: what a key does while its
 *   text field has the focus. One line for each key.
 * - `@material: NavigationBar`, with a [PenpotMaterial3Component]: it is that one in the theme of
 *   Material 3. Only on a main.
 * - `@shadow-from-image`: the drop shadows of its root take the most vivid color of its photo, read
 *   in the app; Penpot's color is the one they have until it is read. It has no value. Only on a
 *   main.
 * - `@glow: reflection` or `@glow: color`, with a value of [PenpotGlow]: the drop shadows of a
 *   picture take their color from it. On the picture, a copy of an image or a layer with its photo,
 *   on a board with only one, or on a main, whose root is that board.
 * - `@scroll: horizontal`, with a value of [PenpotScroll]: a row of one line scrolls the layers
 *   that don't fit in its width. On a main, its root row; on a copy, the copy in its place.
 * - `@calendar: month`, with a value of [PenpotCalendarView]: its days are the ones of a calendar,
 *   which takes real dates. On a main, `month`, `week` or `months`, and on a board of a screen with
 *   the twelve copies of a `@calendar: month`, `year`.
 * - `@scaled: size = compact`, a [PenpotStateVariant]: those variants are only a smaller drawing of
 *   a calendar, or of its days, which its composable scales itself. Only on a main.
 * - `@lines: 2`, with [PenpotLines]: the most lines of a text, which ends with an ellipsis if it
 *   has more. On a main or on a copy, `@lines: title = 2` says which text.
 * - `@shrink: value = type.title`, a [PenpotShrink]: a text gets smaller to fit in its line, or in
 *   its `@lines`, down to the size of that typography token, before its ellipsis. Only on a main.
 * - `@collapse: label`: a button with an icon hides that text where its row has no room for it: see
 *   [PenpotCollapse].
 * - `@spin`: it turns forever, as the ring of something that is loading. It has no value.
 * - `@navigation`: it is a menu or a bar of a screen, which a screen under construction still
 *   draws. On a main, on a copy or on a board of a screen. It has no value.
 * - `@under-construction`: on a main, it is the notice of the screens under construction, and in
 *   the name of the board of a screen, after its width ([ofScreen]), that board is one of them: see
 *   [PenpotUnderConstruction]. It has no value.
 * - `@title: <text>`: what the button of the notice of a screen under construction that goes to
 *   this screen says, instead of its name. Only in the name of the board of a screen ([ofScreen]).
 * - `@navigate: Payments · Card`: a click on it goes to that screen, of any file of the design, as
 *   a link of the prototype. On a main, on a copy, or in the name of any layer: see
 *   [PenpotScreenLinks].
 * - `@data`: its texts are data, which the app gives, and not strings of the design. On a main or
 *   on a copy, `@data: title, meta` says which ones.
 * - `@string`: its texts are fixed, so they are strings of the resources, also in a list. On a main
 *   or on a copy, `@string: title, meta` says which ones. `@string: payments.record` gives its text
 *   that key, and `@string: {taken} of {total} seats` says which parts of it are data. With both
 *   `@data` and `@string`, the app chooses one of the strings: see [PenpotStringRules].
 * - `@plural: {count} seat | {count} seats`: a string with a quantity, for one and for the others.
 * - A mark of the project, one of the [customMarks] that its build declares, as `@heatmap`: it is
 *   written by hand, so it isn't generated. It has no value.
 *
 * A layer inside a main that isn't a copy has marks in its name too, as `minus @clickable`
 * ([ofLayer]): only `@clickable` and `@clickable: button`, which make it clicked, `@scroll:
 * horizontal`, which makes it scroll, `@glow` and `@spin`. A board of a screen has `@scroll:
 * horizontal` in its name too, as `filters @scroll: horizontal`, `@calendar: year`, `@glow`,
 * `@navigation`, `@data` or `@string` ([ofBoard]), and no other mark. A text of a main or of a
 * screen has `@lines: 2`, `@data`, `@string` or `@plural` ([ofText]), and no other mark.
 *
 * A line with an `@` that isn't a mark is an error. The other lines of an annotation are free text
 * and are ignored, but one that is exactly a mark without its `@`, as `clickable: tab`, is an error
 * too.
 */
internal class PenpotMarks
private constructor(
    lines: List<String>,
    internal val customMarks: Set<String>,
    /** Where the marks are written: the annotation of a main or the name of a copy. */
    val place: Place,
) {

    constructor(
        annotation: String?,
        customMarks: Set<String> = emptySet(),
    ) : this(annotation.orEmpty().lines(), customMarks, Place.Main)

    /** Where the marks are written, with how a problem says it. */
    enum class Place(val subject: String) {
        Main("the annotation"),
        Copy("the name of the copy"),
        /** The name of a layer inside a main that isn't a copy, as `minus @clickable`. */
        Layer("the name of the layer"),
        /** The name of a board of a screen that isn't a copy, as `filters @scroll: horizontal`. */
        Board("the name of the board"),
        /** The name of a text, of a main or of a screen, as `title @lines: 2`. */
        Text("the name of the text"),
        /** The name of the whole board of a screen, as `Home [wide] @under-construction`. */
        Screen("the name of the screen"),
    }

    /** Why some lines aren't valid marks, with how to fix them. */
    val errors: List<String>

    /** The valid marks as they are written, as `@clickable: button`. */
    val marks: List<String>

    /** The keys of the valid marks, as `clickable`. */
    val markKeys: Set<String>

    val skipsCodegen: Boolean

    val clickable: PenpotClickable?

    /** The names of the copies that aren't clicked. */
    val notClickable: List<String>

    /** The copy of a clickable component whose name has the mark isn't clicked. */
    val isNotClickable: Boolean

    val textField: PenpotTextField?

    /** What Enter does in its text field, or that Enter clicks it, on a button. */
    val enter: PenpotEnter?

    /** If it has the focus when its screen opens. */
    val focus: PenpotFocus?

    /** The names of the layers that the focus skips. */
    val notFocusable: List<String>

    /** Its text field selects all of its text when it gets the focus. */
    val selectOnFocus: Boolean

    /** Its variant `focused` is what its text field draws while it has the focus. */
    val focused: Boolean

    /** The number token with the milliseconds of the change to `focused` or to `error`. */
    val focusedDuration: String?

    /** What `@focused` has written after it. */
    val focusedChange: String?

    /** The variant of `@focused`, if it isn't the one whose value is `focused`. */
    val focusedVariant: PenpotStateVariant?

    /** The text with the message of the error of its text field, with `@error`. */
    val error: String?

    /** The variant of `@error`, if it isn't the one whose value is `error`. */
    val errorVariant: PenpotStateVariant?

    /** The variants that are only a smaller drawing, with `@scaled`. */
    val scaled: PenpotStateVariant?

    /** What each key does while its text field has the focus, with `@key`. */
    val keys: List<PenpotKeyBinding>

    /** The official component that it is in the theme of Material 3. */
    val material: PenpotMaterial3Component?

    /** The mark of the project that it has, without its `@`, as it is written by hand. */
    val custom: String?

    /** The drop shadows of its root take the color of its photo, with `@shadow-from-image`. */
    val shadowFromImage: Boolean

    /** What the drop shadows of its picture are, with `@glow`. */
    val glow: PenpotGlow?

    /** The direction in which it scrolls the layers that don't fit, with `@scroll`. */
    val scroll: PenpotScroll?

    /** The calendar that it is, with `@calendar`. */
    val calendar: PenpotCalendarView?

    /** The most lines of its texts, with `@lines`. */
    val maxLines: List<PenpotLines>

    /** The texts that get smaller to fit, with `@shrink`. */
    val shrinks: List<PenpotShrink>

    /** The text that it hides where its row has no room for it, with `@collapse`. */
    val collapse: String?

    /** It turns forever, with `@spin`. */
    val spins: Boolean

    /** A screen under construction still draws it, with `@navigation`. */
    val isNavigation: Boolean

    /** The notice of the screens under construction, or one of them, by its [place]. */
    val underConstruction: Boolean

    /** What the buttons that go to its screen say, with `@title`. */
    val title: String?

    /** The screen that a click on it goes to, with `@navigate`: see [PenpotScreenLinks]. */
    val navigate: String?

    /**
     * The state of that screen that a click goes to, with `@state` next to `@navigate`. On the
     * board of a screen, the screen that it is a state of, if it says it: see [isState].
     */
    val state: String?

    /** Where a click leaves the app to, with `@external`, as `Google`. */
    val external: String?

    /** The click goes to a screen that isn't drawn yet, with `@missing`. */
    val isMissing: Boolean

    /** The name of the screen that isn't drawn yet, with `@missing: <screen>`, or null. */
    val missing: String?

    /** The click is custom behaviour of the app, with `@action`. */
    val isAction: Boolean

    /** What the app does, with `@action: <text>`, or null. It only informs. */
    val action: String?

    /** The screen is opened from outside the app, with `@entry`. Only on the board of a screen. */
    val isEntry: Boolean

    /** What opens it from outside, with `@entry: <text>`, or null. It only informs. */
    val entry: String?

    /** The board of a screen is a state of another one, with `@state`. */
    val isState: Boolean

    /** The texts that are data, with `@data`: the names of some, or null for all of them. */
    val data: List<String?>

    /** The texts that are strings, with `@string`: which ones, a key or a pattern, or null. */
    val strings: List<String?>

    /** The strings with a quantity, with `@plural`. */
    val plurals: List<String>

    /** What it is for who can't see it, with `@accessible-name`, as `Previous day` for an arrow. */
    val accessibleName: String?

    /** It isn't generated, and a copy of it in another component is a slot. */
    val isSkipped: Boolean
        get() = skipsCodegen || custom != null

    init {
        val errors: MutableList<String> = mutableListOf()
        val marks: MutableList<Pair<String, String?>> = mutableListOf()
        val subject: String = place.subject
        lines.map(String::trim).filter(String::isNotEmpty).forEach { line ->
            val isMark: Boolean = line.startsWith(Sign)
            val text: String = line.removePrefix(Sign)
            val key: String = text.substringBefore(":").trimEnd()
            val value: String? = if (":" in text) text.substringAfter(":").trim() else null
            val error: String? =
                when {
                    isMark -> markError(line, key.lowercase(), value)
                    place == Place.Main -> missingSignError(line, key, value)
                    else -> "$subject has `$line`, which isn't a mark: write it as `$Sign$line`"
                }
            when {
                error != null -> errors += error
                isMark -> marks += key.lowercase() to value
            }
        }
        fun values(key: String): List<String?> =
            marks.filter { it.first == key }.map { it.second }.distinct()
        listOf(
                Clickable,
                TextField,
                Material,
                Enter,
                Focus,
                Glow,
                Scroll,
                Calendar,
                Focused,
                Error,
                Scaled,
                Collapse,
                Title,
                Navigate,
                State,
                External,
                Missing,
                Action,
                Entry,
                AccessibleName,
            )
            .forEach { key ->
                val values: List<String?> = values(key)
                if (values.size > 1) {
                    errors +=
                        "$subject has ${values.joinToString(" and ") { "`${mark(key, it)}`" }}: " +
                            "keep one"
                }
            }
        if (values(Clickable).isNotEmpty() && values(TextField).isNotEmpty()) {
            errors +=
                "$subject has `${mark(Clickable)}` and `${mark(TextField)}`: a component is " +
                    "clicked whole or its text is edited, so keep one"
        }
        val custom: List<String> = marks.map { it.first }.filter { it in customMarks }.distinct()
        if (custom.size > 1) {
            errors += "$subject has ${custom.joinToString(" and ") { "`${mark(it)}`" }}: keep one"
        }
        this.custom = custom.firstOrNull()
        this.marks = marks.map { (key, value) -> mark(key, value) }.distinct()
        markKeys = marks.map { it.first }.toSet()
        skipsCodegen = values(Codegen).isNotEmpty()
        clickable =
            values(Clickable).firstOrNull().let { value ->
                if (values(Clickable).isEmpty()) null
                else PenpotClickable.entries.firstOrNull { it.value == value?.lowercase() }
            }
        notClickable = values(NotClickable).filterNotNull()
        isNotClickable = place == Place.Copy && null in values(NotClickable)
        notFocusable = values(NotFocusable).filterNotNull()
        selectOnFocus = values(SelectOnFocus).isNotEmpty()
        focused = values(Focused).isNotEmpty()
        val change: PenpotFocusedChange? = PenpotFocusedChange.of(values(Focused).firstOrNull())
        focusedVariant = change?.variant
        focusedDuration = change?.duration
        focusedChange = change?.value
        errorVariant = errorVariantOf(values(Error).firstOrNull())
        error =
            values(Error).firstOrNull()?.let {
                if (errorVariant == null) it else it.substringBeforeLast(ErrorSeparator).trim()
            }
        scaled = PenpotStateVariant.of(values(Scaled).firstOrNull())
        keys = values(Key).mapNotNull(PenpotKeyBinding::of).distinct()
        keys
            .groupBy { it.key }
            .filterValues { it.size > 1 }
            .forEach { (key, bindings) ->
                errors +=
                    "$subject has ${bindings.joinToString(" and ") { "`${mark(Key, it.value)}`" }}: " +
                        "the key `${key.value}` does one thing, so keep one"
            }
        maxLines = values(Lines).mapNotNull(PenpotLines::of).distinct()
        maxLines
            .groupBy { it.layer }
            .filterValues { it.size > 1 }
            .forEach { (layer, counts) ->
                val what: String = if (layer == null) "a text" else "the text `$layer`"
                errors +=
                    "$subject has ${counts.joinToString(" and ") { "`${linesMark(it.count, layer)}`" }}: " +
                        "$what has one maximum of lines, so keep one"
            }
        shrinks = values(Shrink).mapNotNull(PenpotShrink::of).distinct()
        shrinks
            .groupBy { it.layer }
            .filterValues { it.size > 1 }
            .forEach { (layer, sizes) ->
                errors +=
                    "$subject has ${sizes.joinToString(" and ") { "`${mark(Shrink, it.value)}`" }}: " +
                        "the text `$layer` has one smallest size, so keep one"
            }
        collapse = values(Collapse).firstOrNull()
        spins = values(Spin).isNotEmpty()
        isNavigation = values(Navigation).isNotEmpty()
        underConstruction = values(UnderConstruction).isNotEmpty()
        title = values(Title).firstOrNull()
        navigate = values(Navigate).firstOrNull()
        state = values(State).firstOrNull()
        isState = place == Place.Screen && values(State).isNotEmpty()
        external = values(External).firstOrNull()
        isMissing = values(Missing).isNotEmpty()
        missing = values(Missing).firstOrNull()
        isAction = values(Action).isNotEmpty()
        action = values(Action).firstOrNull()
        isEntry = values(Entry).isNotEmpty()
        entry = values(Entry).firstOrNull()
        if (isState && isEntry) {
            errors +=
                "$subject has `${mark(Entry)}` and `${mark(State)}`: a state is shown by its " +
                    "screen, and a screen is opened from outside, so keep one"
        }
        accessibleName = values(AccessibleName).firstOrNull()
        data = values(Data)
        strings = values(Text)
        plurals = values(Plural).filterNotNull()
        shadowFromImage = values(ShadowFromImage).isNotEmpty()
        glow =
            PenpotGlow.entries.firstOrNull { it.value == values(Glow).firstOrNull()?.lowercase() }
        glow
            ?.takeIf { shadowFromImage }
            ?.let {
                errors +=
                    "$subject has `${mark(ShadowFromImage)}` and `${mark(Glow, it.value)}`, which " +
                        "both say the color of its shadows: keep one"
            }
        scroll =
            PenpotScroll.entries.firstOrNull {
                it.value == values(Scroll).firstOrNull()?.lowercase()
            }
        calendar =
            PenpotCalendarView.entries.firstOrNull {
                it.value == values(Calendar).firstOrNull()?.lowercase()
            }
        textField =
            values(TextField).firstOrNull().let { value ->
                if (values(TextField).isEmpty()) null
                else PenpotTextField.entries.firstOrNull { it.value == value?.lowercase() }
            }
        enter =
            PenpotEnter.entries.firstOrNull { it.value == values(Enter).firstOrNull()?.lowercase() }
        focus =
            PenpotFocus.entries.firstOrNull { it.value == values(Focus).firstOrNull()?.lowercase() }
        material = PenpotMaterial3Component.of(values(Material).firstOrNull())
        if (place == Place.Main) errors += enterErrors() + fieldErrors()
        this.errors = errors.distinct()
    }

    /**
     * How many letters to add, remove or change to write [key], whatever its spaces and hyphens.
     */
    internal fun String.distanceTo(key: String): Int {
        val first: String = filter(Char::isLetter)
        val second: String = key.filter(Char::isLetter)
        var previous: List<Int> = (0..second.length).toList()
        first.forEachIndexed { row, letter ->
            val current: MutableList<Int> = mutableListOf(row + 1)
            second.forEachIndexed { column, other ->
                val change: Int = previous[column] + if (letter == other) 0 else 1
                current += minOf(change, previous[column + 1] + 1, current[column] + 1)
            }
            previous = current
        }
        return previous.last()
    }

    companion object {
        const val Codegen: String = "codegen"
        const val Clickable: String = "clickable"
        const val NotClickable: String = "not-clickable"
        const val TextField: String = "text-field"

        const val Enter: String = "enter"
        const val Focus: String = "focus"
        const val NotFocusable: String = "not-focusable"
        const val SelectOnFocus: String = "select-on-focus"
        const val Key: String = "key"

        /** The marks whose value has the name of a layer, which keeps its case. */
        internal val NamedValues: Set<String> =
            setOf(
                "not-clickable",
                "not-focusable",
                "lines",
                "shrink",
                "focused",
                "error",
                "scaled",
                "collapse",
                "navigate",
                "state",
                "external",
                "missing",
                "action",
                "entry",
                "accessible-name",
            )

        const val Material: String = "material"
        const val ShadowFromImage: String = "shadow-from-image"
        const val Glow: String = "glow"
        const val Scroll: String = "scroll"
        const val Lines: String = "lines"
        const val Calendar: String = "calendar"
        const val Shrink: String = "shrink"
        const val Spin: String = "spin"
        const val Focused: String = "focused"
        const val Error: String = "error"
        const val Scaled: String = "scaled"
        const val Collapse: String = "collapse"
        const val Navigation: String = "navigation"
        const val UnderConstruction: String = "under-construction"
        const val Title: String = "title"
        const val Navigate: String = "navigate"
        const val State: String = "state"
        const val External: String = "external"
        const val Missing: String = "missing"
        const val Action: String = "action"
        const val Entry: String = "entry"
        const val AccessibleName: String = "accessible-name"

        /** The marks that say where a click goes, or why it goes nowhere. */
        val ClickMarks: Set<String> = setOf(Navigate, State, External, Missing, Action)

        /** The words of those marks, which are free text in an annotation without their `@`. */
        internal val NavigationWords: Set<String> = ClickMarks + Entry

        /** The marks of the whole board of a screen. */
        internal val ScreenMarks: Set<String> = setOf(UnderConstruction, Title, Entry, State)
        const val Data: String = "data"
        const val Text: String = "string"
        const val Plural: String = "plural"

        /** The marks of a board of a screen that isn't a copy. */
        internal val BoardMarks: Set<String> =
            setOf(Scroll, Calendar, Glow, Navigation, Data, Text) + ClickMarks

        /** The marks of a layer inside a main that isn't a copy. */
        internal val LayerMarks: Set<String> =
            setOf(Clickable, Glow, Scroll, Spin, AccessibleName) + ClickMarks

        /** The marks of a text. */
        internal val TextMarks: Set<String> = setOf(Lines, Data, Text, Plural) + ClickMarks

        /** The marks that take no value. */
        internal val WithoutValue: Set<String> =
            setOf(ShadowFromImage, SelectOnFocus, Spin, Navigation, UnderConstruction)

        internal val Keys: List<String> =
            listOf(
                Codegen,
                Clickable,
                NotClickable,
                TextField,
                Enter,
                Focus,
                NotFocusable,
                SelectOnFocus,
                Key,
                Focused,
                Error,
                Material,
                ShadowFromImage,
                Glow,
                Scroll,
                Lines,
                Shrink,
                Calendar,
                Scaled,
                Collapse,
                Spin,
                Navigation,
                UnderConstruction,
                Title,
                Navigate,
                State,
                External,
                Missing,
                Action,
                Entry,
                AccessibleName,
                Data,
                Text,
                Plural,
            )

        /**
         * The marks that say how a component is generated, so they are only marks of the annotation
         * of its main: a copy can't have them in its name.
         */
        val MainOnly: Set<String> =
            setOf(
                Codegen,
                NotClickable,
                Material,
                ShadowFromImage,
                Calendar,
                Shrink,
                Focused,
                Error,
                Scaled,
            )

        /**
         * The [marks] in the layer name of a copy, as `@text-field: multiline`, read with the rules
         * of the marks of a main, and the [customMarks] of the build.
         */
        fun ofCopy(marks: List<String>, customMarks: Set<String> = emptySet()): PenpotMarks =
            PenpotMarks(marks, customMarks, Place.Copy)

        /**
         * The [marks] in the name of a layer inside a main that isn't a copy, as `@clickable` in
         * `minus @clickable`: only `@clickable` and `@clickable: button`, which make it clicked,
         * with a callback of the component, as `onMinusClick`, `@scroll: horizontal`, which makes a
         * row scroll the layers that don't fit in its width, `@glow`, on a picture or its board,
         * and `@spin`, which turns it.
         */
        fun ofLayer(marks: List<String>): PenpotMarks = PenpotMarks(marks, emptySet(), Place.Layer)

        /**
         * The [marks] in the name of a board of a screen that isn't a copy, as `@scroll:
         * horizontal` in `filters @scroll: horizontal`: only `@scroll: horizontal`, which makes it
         * scroll the layers that don't fit in its width, `@calendar: year`, which makes it the
         * months of every year, `@glow`, on the board of a picture, `@navigation`, which keeps it
         * in a screen under construction, and `@data` or `@string`, which say what its texts are.
         */
        fun ofBoard(marks: List<String>): PenpotMarks = PenpotMarks(marks, emptySet(), Place.Board)

        /**
         * The [marks] in the name of a text of a main or of a screen, as `@lines: 2` in
         * `title @lines: 2`: only the most lines that it takes, and if it is data or a string, with
         * `@data`, `@string` or `@plural`.
         */
        fun ofText(marks: List<String>): PenpotMarks = PenpotMarks(marks, emptySet(), Place.Text)

        /**
         * The [marks] in the name of the whole board of a screen, after its width, as
         * `@under-construction` in `Home [wide] @under-construction`: only that one and `@title`,
         * what the buttons that go to it say, in any order.
         */
        fun ofScreen(marks: List<String>): PenpotMarks =
            PenpotMarks(marks, emptySet(), Place.Screen)

        /** Why [screen] can't be the name of the screen of a `@navigate`, or null if it can. */
        fun navigateError(screen: String): String? {
            val name: String = screen.replace(WidthSuffix, "")
            return when {
                name.isBlank() ->
                    "has no screen: write the name of the one that it goes to, as " +
                        "`${mark(Navigate, "Payments · Card")}`"
                name != screen ->
                    "has a width, and a link goes to the screen at both: write " +
                        "`${mark(Navigate, name)}`"
                else -> null
            }
        }

        /** The width of a board, as the one of `Home [wide]`. */
        internal val WidthSuffix: Regex = Regex("""\s*\[(narrow|wide)]\s*$""")

        /** The `@lines` mark of [count] lines of the text [layer], as `@lines: title = 2`. */
        fun linesMark(count: Int, layer: String?): String =
            mark(Lines, if (layer == null) "$count" else "$layer = $count")

        /**
         * The keys of the marks of [lines], as `bar-inset` for `@bar-inset`, valid or not, to find
         * one without reading the others.
         */
        fun keysOf(lines: List<String>): Set<String> =
            lines
                .map(String::trim)
                .filter { it.startsWith(Sign) }
                .map { it.removePrefix(Sign).substringBefore(":").trim().lowercase() }
                .toSet()

        /** The marks of the bars, which the generation draws, so no project declares them. */
        private val BarMarks: Set<String> = PenpotScreenReferences.BarMarks

        /** What a line of a mark starts with. */
        internal const val Sign: String = "@"

        /** How many letters a mistyped mark can have wrong, to suggest the one it looks like. */
        internal const val SimilarLetters: Int = 2

        /** The name of a mark, as `heat-map`. */
        internal val CustomName: Regex = Regex("[a-z][a-z0-9]*(-[a-z0-9]+)*")

        /**
         * The [names] of the marks that a project declares with `customMarks("heatmap")`, and the
         * ones of the bars, or it fails if one is a built-in mark or isn't a valid name.
         */
        fun customMarks(names: List<String>): Set<String> =
            names
                .onEach { name ->
                    val valid: String =
                        name
                            .trim()
                            .lowercase()
                            .split(Regex("[^a-z0-9]+"))
                            .filter(String::isNotEmpty)
                            .joinToString("-")
                    if (valid in Keys) {
                        penpotFail(
                            "`${mark(valid)}` is a built-in mark; remove it from `customMarks`"
                        )
                    }
                    if (!CustomName.matches(name)) {
                        val example: String = valid.takeIf(CustomName::matches) ?: "map"
                        penpotFail(
                            "`customMarks(\"$name\")` isn't a valid name of a mark: write it without " +
                                "the `$Sign`, in lowercase letters, digits and hyphens, and with a " +
                                "letter first, as `customMarks(\"$example\")`"
                        )
                    }
                }
                .toSet() + BarMarks

        /** The line of a mark, as `@clickable: button`. */
        fun mark(key: String, value: String? = null): String =
            if (value.isNullOrEmpty()) "$Sign$key" else "$Sign$key: $value"
    }
}
