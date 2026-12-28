package com.javiersc.penpot.gradle.plugin.internal

/**
 * The class of the resources of Compose with the strings or the images, as `sample.resources.Res`.
 */
internal data class PenpotResources(val packageName: String, val className: String)

/** A string of the resources: its text, or the ones of its quantities. */
internal data class PenpotStringEntry(
    val key: String,
    /** The text for one, null without a quantity. */
    val one: String?,
    val text: String,
    /** Where it is, for who translates it. */
    val note: String,
)

/** The strings of the screens, and what to check in the design about them. */
internal class PenpotGeneratedStrings(
    val entries: List<PenpotStringEntry>,
    /**
     * The texts with words and a number or a quote, which stay as parameters until a mark says it.
     */
    val undecided: List<String>,
    /** The texts of the components with many different ones, which could be data. */
    val review: List<String>,
    /** The texts of the lists that no mark says what they are, which could be fixed options. */
    val lists: List<String>,
    /** The strings that look like a name, as `Jane Doe`, which could be data. */
    val names: List<String>,
    /** The strings that components of different roles share, which another language can't. */
    val roles: List<String>,
)

/**
 * The strings that the generated screens use. While the screens are generated each one is a mark in
 * the code, and its key is known at the end: a string of a state of a screen has the key of the one
 * of its screen.
 */
internal class PenpotStrings(
    val resources: PenpotResources,
    /** The key of the string that says the words of an example, null if it isn't translated. */
    val exampleKey: (String) -> String? = { null },
) {

    /** How the key of a string is, when its mark doesn't give it one. */
    enum class Naming {
        /** The one of its text, shared by the ones with the same text. */
        Shared,
        /** The one of its layer in its component, as the ones that the main says. */
        Component,
        /** The one of its layer in its screen. */
        Layer,
    }

    /** A string of a screen, once for all of the places with the same one. */
    data class Use(
        val screen: String,
        /** The names of the copies down to it, from the one of the screen. */
        val path: List<String>,
        /** The name of the text in its component, or in the screen. */
        val layer: String,
        val component: String?,
        val text: String,
        val form: PenpotStringForm?,
        val key: String?,
        val naming: Naming,
    ) {
        val place: String =
            "`$screen`: `${(path + layer).filter(String::isNotEmpty).joinToString(" › ")}`"

        /** What it says, which the ones with the same key have the same. */
        val content: Any = form ?: text
    }

    private val uses: MutableList<Use> = mutableListOf()

    /** The data of the strings that isn't a whole number in some place, by string. */
    private val words: MutableSet<Pair<PenpotStringForm, String>> = mutableSetOf()

    /** The boards of each text to check, once for all of the ones that have it. */
    private class Places {
        private val boards: MutableMap<String, MutableSet<String>> = linkedMapOf()

        fun add(board: String, where: String, text: String) {
            val says = "$where says `${text.replace("\n", " ")}`"
            boards.getOrPut(says, ::linkedSetOf) += board
        }

        fun lines(): List<String> =
            boards
                .map { (says, boards) ->
                    val more: String =
                        when (boards.size) {
                            1 -> ""
                            2 -> ", and in 1 more board"
                            else -> ", and in ${boards.size - 1} more boards"
                        }
                    "${boards.first()}: $says$more"
                }
                .sorted()
    }

    private val undecided = Places()

    /** The unmarked texts that look like a name. */
    private val names = Places()

    /** The unmarked texts of each layer of a component. */
    private val unmarked: MutableMap<String, MutableSet<String>> = sortedMapOf()

    /** The code of the string of [use], with the [arguments] of its data. */
    fun code(use: Use, values: Map<String, String> = emptyMap(), arguments: List<String>): String {
        if (use !in uses) uses += use
        use.form?.let { form ->
            values.forEach { (name, value) -> if (!isNumber(value)) words += form to name }
        }
        val resource: String = "$Mark${uses.indexOf(use)}$Mark"
        val isPlural: Boolean = use.form?.quantity != null
        val function: String = if (isPlural) PluralFunction else StringFunction
        val type: String = if (isPlural) "plurals" else "string"
        return (listOf("$function(${resources.className}.$type.$resource") + arguments)
            .joinToString(", ") + ")"
    }

    fun undecided(board: String, where: String, text: String): Unit =
        undecided.add(board, where, text)

    /** The unmarked words of the lists, by layer of a component or of a screen. */
    private val listed: MutableMap<String, MutableSet<String>> = sortedMapOf()

    /** A [text] of a list that no mark says what it is, of a component or a screen, its [owner]. */
    fun listed(owner: String, layer: String, text: String) {
        listed.getOrPut("`$owner`: `$layer`", ::linkedSetOf) += text.replace("\n", " ")
    }

    /** A string of a [layer] that no mark says that it is one, of a [component] or of a screen. */
    fun unmarked(
        component: String?,
        layer: String,
        board: String,
        where: String,
        text: String,
    ) {
        if (isName(text)) names.add(board, where, text)
        if (component != null) unmarked.getOrPut("`$component`: `$layer`", ::sortedSetOf) += text
    }

    private val keys: List<String> by lazy {
        val names: Map<Use, String> = layerNames()
        val layers: Map<Triple<String, List<String>, String>, Use> =
            uses
                .filter { it.naming == Naming.Layer && it.key == null }
                .associateBy { Triple(it.screen, it.path + it.layer, it.text) }
        uses.map { use ->
            when {
                use.key != null -> use.key
                use.naming == Naming.Shared -> PenpotStringKeys.ofText(use.text)
                use.naming == Naming.Component ->
                    PenpotStringKeys.ofNames(
                        listOf(use.component.orEmpty().substringAfterLast("/"), use.layer)
                    )
                else -> {
                    // A state of a screen has the strings of its screen
                    val parent: Use? =
                        parents(use.screen).firstNotNullOfOrNull {
                            layers[Triple(it, use.path + use.layer, use.text)]
                        }
                    names.getValue(parent ?: use)
                }
            }
        }
    }

    /** The key of each string named after its layer, unique in its screen. */
    private fun layerNames(): Map<Use, String> =
        uses
            .filter { it.naming == Naming.Layer && it.key == null }
            .groupBy { it.screen }
            .flatMap { (screen, uses) ->
                val counts: MutableMap<Use, Int> = uses.associateWith { 1 }.toMutableMap()
                fun name(use: Use): String =
                    PenpotStringKeys.ofNames(
                        listOf(screen) + use.path.takeLast(counts.getValue(use)) + use.layer
                    )
                while (true) {
                    val growing: List<Use> =
                        uses
                            .groupBy(::name)
                            .values
                            // The boards of a screen draw the same layer, so it is one string
                            .filter { same -> same.distinctBy { it.path }.size > 1 }
                            .flatten()
                            .filter { counts.getValue(it) < it.path.size }
                    if (growing.isEmpty()) break
                    growing.forEach { counts[it] = counts.getValue(it) + 1 }
                }
                uses.map { it to name(it) }
            }
            .toMap()

    /** The screens that a state is of, the first one first, as `Settings` of `Settings - Saved`. */
    private fun parents(screen: String): List<String> {
        val ends: List<Int> = Separator.findAll(screen).map { it.range.first }.toList()
        return ends.map { screen.take(it).trim() }
    }

    /** The [code] of a file with the keys of its strings, and their imports. */
    fun resolved(code: String): String {
        if (Mark !in code) return code
        val imports: MutableSet<String> =
            sortedSetOf("${resources.packageName}.${resources.className}")
        val named: String =
            code.replace(Regex("$Mark([0-9]+)$Mark")) { match ->
                val key: String = keys[match.groupValues[1].toInt()]
                imports += "${resources.packageName}.$key"
                key
            }
        val lines: List<String> = named.lines()
        val written: List<String> = lines.filter { it.startsWith(ImportPrefix) }
        imports += written.map { it.removePrefix(ImportPrefix) }
        val first: Int = lines.indexOfFirst { it.startsWith(ImportPrefix) }
        return (lines.take(first) +
                imports.map { ImportPrefix + it } +
                lines.drop(first).dropWhile { it.startsWith(ImportPrefix) })
            .joinToString("\n")
    }

    /** The strings of the screens, and a violation for each key with different texts. */
    fun generated(violation: (PenpotScreenViolation) -> Unit): PenpotGeneratedStrings {
        val byKey: Map<String, List<Use>> =
            uses.indices.groupBy(keys::get) { uses[it] }.toSortedMap()
        val entries: List<PenpotStringEntry> = byKey.map { (key, uses) ->
            val contents: List<Use> = uses.distinctBy { it.content }
            if (contents.size > 1) {
                val written: String =
                    contents.joinToString(" and ") { "${says(it)} in ${it.place}" }
                violation(
                    PenpotScreenViolation(
                        contents.first().screen,
                        PenpotScreenRule.Texts,
                        "the string `$key` has different texts, $written: write the same one, or give one its own key, as `${PenpotMarks.said(PenpotMarks.Text, "${contents.last().screen.words().joinToString(".").lowercase()}.$key")}`",
                    )
                )
            }
            entry(key, uses)
        }
        val review: List<String> =
            unmarked
                .filterValues { it.size >= ReviewedTexts }
                .map { (layer, texts) -> examples(layer, texts) }
        val roles: List<String> =
            byKey
                .filterValues { uses -> uses.all { it.naming == Naming.Shared && it.key == null } }
                .filterValues { uses -> " " !in uses.first().text.trim() }
                .mapValues { (_, uses) -> uses.map(::role).distinct().sorted() }
                .filterValues { it.size > 1 }
                .map { (key, roles) -> "`$key` is ${roles.joinToString { "`$it`" }}" }
        return PenpotGeneratedStrings(
            entries = entries,
            undecided = undecided.lines(),
            review = review,
            lists = listed.map { (layer, texts) -> examples(layer, texts) },
            names = names.lines(),
            roles = roles,
        )
    }

    private fun examples(layer: String, texts: Set<String>): String {
        val count: String = if (texts.size == 1) "1 text" else "${texts.size} texts"
        return "$layer has $count, as ${texts.take(ReviewedExamples).joinToString { "`$it`" }}"
    }

    private fun says(use: Use): String =
        use.form?.let { "`${listOfNotNull(it.one, it.other).joinToString(" | ")}`" }
            ?: "`${use.text}`"

    private fun entry(key: String, uses: List<Use>): PenpotStringEntry {
        val use: Use = uses.first()
        val form: PenpotStringForm =
            use.form ?: return PenpotStringEntry(key, one = null, use.text, note(uses))
        val numbers: Set<String> = form.names.filter { form to it !in words }.toSet()
        val (one: String?, other: String) = form.formatted(numbers)
        return PenpotStringEntry(key, one, other, "${note(uses)}, as ${use.text}")
    }

    /** Where a string is: its components if they share it, or its layer in its screen. */
    private fun note(uses: List<Use>): String {
        val first: Use = uses.first()
        return if (first.naming == Naming.Layer) {
            (listOf(first.screen) + first.path + first.layer)
                .filter(String::isNotEmpty)
                .joinToString(" › ")
        } else {
            uses.map(::role).distinct().sorted().joinToString()
        }
    }

    private fun role(use: Use): String =
        listOfNotNull(use.component?.trim(), use.layer).joinToString(" › ")

    companion object {
        const val StringFunction: String = "penpotString"
        const val PluralFunction: String = "penpotPlural"

        /** The file of [helpers]. */
        const val File: String = "PenpotScreenStrings.kt"

        private const val Mark: String = "\u0004"
        private const val ImportPrefix: String = "import "

        /** The code of a string without data, while its key isn't known. */
        val PlainCall: Regex = Regex("""$StringFunction\(\w+\.string\.$Mark\d+$Mark\)""")

        /** What separates the names of a screen and of its state, as `Settings - Saved`. */
        private val Separator: Regex = Regex("""\s+[-–·]\s+""")

        /** The different texts of a layer from which it is reported if no mark says what it is. */
        private const val ReviewedTexts: Int = 6
        private const val ReviewedExamples: Int = 4

        /** The words of a name that don't start in uppercase, as in `Jane of Lisbon`. */
        private val NameLinks: Set<String> = setOf("and", "de", "del", "la", "of", "the", "y")

        /** If a text looks like a name, as `Jane Doe`: some words that start in uppercase. */
        fun isName(text: String): Boolean {
            val words: List<String> =
                text.trim().split(Regex("""\s+""")).filter { it !in NameLinks }
            return words.size > 1 &&
                words.all { it.first().isUpperCase() } &&
                text.any(Char::isLowerCase)
        }

        /** If the data of a string is a whole number, which is an `Int`. */
        fun isNumber(value: String): Boolean = value.length < 10 && value.all { it in '0'..'9' }

        /** The composables that draw the strings, also longer to find the ones that don't fit. */
        fun helpers(packageName: String): String =
            """
            |// Generated from the Penpot screens. Do not edit it.
            |
            |package $packageName
            |
            |import androidx.compose.runtime.Composable
            |import androidx.compose.runtime.ProvidableCompositionLocal
            |import androidx.compose.runtime.staticCompositionLocalOf
            |import org.jetbrains.compose.resources.PluralStringResource
            |import org.jetbrains.compose.resources.StringResource
            |import org.jetbrains.compose.resources.pluralStringResource
            |import org.jetbrains.compose.resources.stringResource
            |
            |/**
            | * If the strings of the screens are drawn 30 % longer and with accents, as `[Sàvé ùn]`, to
            | * find the ones that don't fit, and the texts without accents, which aren't strings. Only
            | * for previews and screenshots.
            | */
            |internal val LocalPenpotLongStrings: ProvidableCompositionLocal<Boolean> =
            |    staticCompositionLocalOf { false }
            |
            |/** The string [resource] with its [arguments]. */
            |@Composable
            |internal fun $StringFunction(resource: StringResource, vararg arguments: Any): String =
            |    drawn(stringResource(resource, *arguments))
            |
            |/** The string [resource] for a [quantity], with its [arguments]. */
            |@Composable
            |internal fun $PluralFunction(
            |    resource: PluralStringResource,
            |    quantity: Int,
            |    vararg arguments: Any,
            |): String = drawn(pluralStringResource(resource, quantity, *arguments))
            |
            |@Composable
            |private fun drawn(text: String): String {
            |    if (!LocalPenpotLongStrings.current) return text
            |    val accented: String =
            |        text
            |            .map { letter ->
            |                val index: Int = PlainLetters.indexOf(letter)
            |                if (index < 0) letter else AccentedLetters[index]
            |            }
            |            .joinToString("")
            |    val extra: Int = (text.length * 3 + 9) / 10
            |    val longer: String = MoreText.repeat(extra / MoreText.length + 1).take(extra)
            |    return "[${'$'}accented${'$'}longer]"
            |}
            |
            |private const val PlainLetters: String = "aeiounAEIOUN"
            |private const val AccentedLetters: String = "àéîöùñÀÉÎÖÙÑ"
            |private const val MoreText: String = " ùn dòs três"
            |"""
                .trimMargin()
    }
}
