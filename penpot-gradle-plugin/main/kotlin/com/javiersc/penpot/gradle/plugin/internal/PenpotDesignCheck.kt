package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A place of the design that breaks a rule. */
internal data class PenpotDesignFault(
    /** The app of a screen, or its Penpot file without apps, or [Tokens] or [Components]. */
    val app: String,
    /** The flow of a screen or the group of a component, as the directory of its file. */
    val flow: String,
    /** The board, as `Home [wide]`, the screen, as `Home`, or the component. */
    val owner: String,
    /** The names of the layers down to the one that breaks the rule, empty for the owner. */
    val layer: List<String>,
    /** The name of the rule, as `Sizes`. */
    val rule: String,
    /** What is wrong and how to fix it. */
    val message: String,
    /** The component whose own faults are the cause of this one, null for a real one. */
    val cause: String? = null,
) {
    companion object {
        const val Tokens: String = "Tokens"
        const val Components: String = "Components"
    }
}

/** A board of a screen, or one that isn't a screen. */
internal data class PenpotCheckedBoard(
    /** The app of the board, or its Penpot file without apps. */
    val app: String,
    val flow: String,
    /** The Penpot file of the board. */
    val file: String,
    /** The board, as `Home [wide]`, or `Trips › Old cover` if it isn't a screen. */
    val name: String,
)

/** What the check of a design finds. */
internal class PenpotCheckedDesign(
    /** The faults of the design, without the ones that only follow from another one. */
    val faults: List<PenpotDesignFault>,
    /** The faults that go away with the ones of their [PenpotDesignFault.cause]. */
    val consequences: List<PenpotDesignFault>,
    /** The boards of the screens, the ones without faults too. */
    val boards: List<PenpotCheckedBoard>,
    /** The names of the components, the ones without faults too, as `Inputs / box`. */
    val components: List<String>,
    /** The boards marked with `@under-construction`, which are checked whole too. */
    val unfinished: Set<String>,
    /** The boards that aren't screens, as they have no suffix of a width. */
    val ignored: List<PenpotCheckedBoard>,
    /** What nobody has confirmed, by title, as the texts that look like data. */
    val doubts: Map<String, List<String>>,
    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    val notes: Map<String, List<String>> = emptyMap(),
    /** What the copies change by hand of their components, a fault only if the project says so. */
    val changedByHand: List<PenpotHandChanges.Group> = emptyList(),
    /** The screens that clicks say aren't drawn yet, each one once, with the clicks. */
    val missing: List<PenpotMissingScreen> = emptyList(),
) {
    /** If there is some fault out of the boards under construction, which aren't finished yet. */
    val hasFinishedFaults: Boolean
        get() = (faults + consequences).any { !isUnfinished(it.owner) }

    /** The [owner] of a fault is a board, or a screen, with all its boards. */
    fun isUnfinished(owner: String): Boolean {
        val owned: List<String> =
            boards.map { it.name }.filter { it == owner || it.startsWith("$owner [") }
        return owned.isNotEmpty() && unfinished.containsAll(owned)
    }
}

/**
 * Checks a design with every rule of the generation, which it runs without keeping its code: the
 * boards under construction whole, and all the faults at once.
 */
internal object PenpotDesignCheck {

    /**
     * The faults of the [design], whose whole screens file is [screens], null without screens, and
     * the ones of its [tokens]. With [hasStrings] the fixed texts of the screens are strings, so
     * each text has to say what it is. What the copies change by hand of their components is a
     * fault if [allowsHandChanges] is false.
     */
    fun check(
        design: PenpotDesign?,
        screens: String?,
        hasStrings: Boolean,
        allowsHandChanges: Boolean = true,
        allowsMissing: Boolean = false,
        tokens: () -> List<String>,
    ): PenpotCheckedDesign {
        val faults: MutableList<PenpotDesignFault> = mutableListOf()
        tokens().forEach { message ->
            faults +=
                PenpotDesignFault(
                    app = PenpotDesignFault.Tokens,
                    flow = "",
                    owner = PenpotDesignFault.Tokens,
                    layer = emptyList(),
                    rule = PenpotDesignFault.Tokens,
                    message = message,
                )
        }
        val hints: PenpotTokenHints? = design?.hints
        val values: MutableList<PenpotDesignFault> = mutableListOf()
        val limits: MutableList<PenpotDesignFault> = mutableListOf()
        if (design != null && hints != null) {
            design.rawValues.forEach { (component, variants) ->
                val messages = variants.mapValues { (_, layers) ->
                    layers.flatMap { (layer, raw) ->
                        PenpotRawValues.messages(raw, hints).map { layer to it }
                    }
                }
                values += ofVariants(component, messages, PenpotComponentRule.Tokens)
            }
            design.ignoredLimits.forEach { (component, variants) ->
                limits += ofVariants(component, variants, PenpotComponentRule.Sizes)
            }
        }
        val components: PenpotGeneratedComponents? = design?.components()
        components?.violations.orEmpty().forEach {
            faults +=
                PenpotDesignFault(
                    app = PenpotDesignFault.Components,
                    flow = PenpotComponentFiles.group(it.component),
                    owner = it.component,
                    layer = it.layer,
                    rule = it.rule.name,
                    message = it.message,
                    cause = it.cause,
                )
        }
        if (design == null || components == null || screens == null) {
            return checked(together(faults, values) + limits, components)
        }
        val generated: PenpotGeneratedScreens =
            design.screens(
                screens = screens,
                components = components,
                stringResources = Resources.takeIf { hasStrings },
                readsUnfinished = true,
                allowsMissing = allowsMissing,
            )
        val root: JsonObject = Json.parseToJsonElement(screens) as JsonObject
        val screenBoards: List<JsonObject> = root.objects("screens")
        val boards: List<PenpotCheckedBoard> = screenBoards.map { board(it, it.name()) }
        // A fault is of a board, of a screen or of an overlay, as the generator says it
        val owners: Map<String, List<PenpotCheckedBoard>> =
            screenBoards
                .zip(boards)
                .flatMap { (json, board) ->
                    val name: String = json.string("screen").orEmpty()
                    listOf(board.name, name, PenpotOverlayKind.screen(name)).map { it to board }
                }
                .groupBy({ it.first }, { it.second })
        (generated.violations + generated.mismatches).forEach {
            val ofOwner: List<PenpotCheckedBoard> = owners[it.screen].orEmpty()
            faults +=
                PenpotDesignFault(
                    app =
                        ofOwner
                            .map(PenpotCheckedBoard::app)
                            .distinct()
                            .sorted()
                            .joinToString(" and ")
                            .ifEmpty { AllScreens },
                    flow = ofOwner.firstOrNull()?.flow.orEmpty(),
                    owner = it.screen,
                    layer = it.layer,
                    rule = it.rule.name,
                    message = it.message,
                    cause = it.cause,
                )
        }
        if (!allowsHandChanges) {
            generated.changedByHand.forEach { group ->
                faults +=
                    PenpotDesignFault(
                        app = PenpotDesignFault.Components,
                        flow = PenpotComponentFiles.group(group.component),
                        owner = group.component,
                        layer = emptyList(),
                        rule = PenpotComponentRule.Overrides.name,
                        message = "${group.sentence}. ${group.changes.joinToString("; ")}",
                    )
            }
        }
        val scrolled: MutableList<String> = mutableListOf()
        val hidden: MutableMap<String, MutableList<String>> = linkedMapOf()
        for ((json: JsonObject, board: PenpotCheckedBoard) in screenBoards.zip(boards)) {
            json.child("root")?.let { root ->
                PenpotScreenNotes.of(root, board.name).forEach { (kind, places) ->
                    hidden.getOrPut(kind, ::mutableListOf) += places
                }
            }
            json.child("root")?.let(PenpotIgnoredLimits::messages).orEmpty().forEach {
                (layer, message) ->
                limits +=
                    PenpotDesignFault(
                        app = board.app,
                        flow = board.flow,
                        owner = board.name,
                        layer = layer,
                        rule = PenpotScreenRule.Sizes.name,
                        message = "`${layer.lastOrNull() ?: board.name}`: $message",
                    )
            }
            PenpotRawValues.read(json).forEach { (layer, raw) ->
                PenpotRawValues.messages(raw, design.hints).forEach { message ->
                    values +=
                        PenpotDesignFault(
                            app = board.app,
                            flow = board.flow,
                            owner = board.name,
                            layer = layer,
                            rule = PenpotScreenRule.Tokens.name,
                            message = "`${layer.lastOrNull() ?: board.name}`: $message",
                        )
                }
                PenpotRawValues.scrolled(raw).forEach {
                    scrolled += "${board.name}: `${layer.joinToString(" › ")}` is $it"
                }
            }
        }
        val strings: PenpotGeneratedStrings? = generated.strings
        return checked(
            together(faults, values) + limits,
            components,
            boards = boards,
            unfinished =
                screenBoards
                    .filter { PenpotUnderConstruction.isMarked(it.strings("marks")) }
                    .map { it.name() }
                    .toSet(),
            ignored =
                root.objects(PenpotScreensExtractor.IgnoredKey).map {
                    board(
                        json = JsonObject(it + ("screen" to JsonPrimitive(it.string("board")))),
                        name = "${it.string("page")} › ${it.string("board")}",
                    )
                },
            doubts =
                mapOf(
                        "Layers with many texts, which are strings: `@data` or `@string`" to
                            strings?.review.orEmpty(),
                        "Texts of lists, which are data: `@string` if they are fixed options" to
                            strings?.lists.orEmpty(),
                        "Strings that look like a name: `@data` if they are" to
                            strings?.names.orEmpty(),
                        "Warnings" to components.warnings + generated.warnings,
                    )
                    .filterValues { it.isNotEmpty() },
            notes =
                (generated.notes +
                        hidden +
                        components.notes +
                        (PenpotScreenNotes.Scrolled to scrolled) +
                        (LeavingNote to generated.leaving) +
                        (ClosedStatesNote to generated.closedStates))
                    .filterValues { it.isNotEmpty() },
            changedByHand = generated.changedByHand.takeIf { allowsHandChanges }.orEmpty(),
            missing = generated.missing,
        )
    }

    /** The faults with the messages of the layers of a [component], by its [variants]. */
    private fun ofVariants(
        component: String,
        variants: Map<String, List<Pair<List<String>, String>>>,
        rule: PenpotComponentRule,
    ): List<PenpotDesignFault> {
        val inVariants: MutableMap<Pair<List<String>, String>, MutableList<String>> = linkedMapOf()
        variants.forEach { (label, layers) ->
            layers.forEach { inVariants.getOrPut(it, ::mutableListOf) += "`$label`" }
        }
        return inVariants.map { (value, labels) ->
            val (layer: List<String>, message: String) = value
            val where: String =
                if (labels.size == variants.size) ""
                else labels.joinToString(prefix = " (", postfix = ")")
            PenpotDesignFault(
                app = PenpotDesignFault.Components,
                flow = PenpotComponentFiles.group(component),
                owner = component,
                layer = layer,
                rule = rule.name,
                message = "`${layer.lastOrNull() ?: "the root board"}`: $message$where",
            )
        }
    }

    /**
     * The [faults] of the generation with the [values] without a token, which say which one to
     * apply: the ones that the generation finds in the same layer are the same ones.
     */
    private fun together(
        faults: List<PenpotDesignFault>,
        values: List<PenpotDesignFault>,
    ): List<PenpotDesignFault> {
        val told: Set<Pair<String, List<String>>> = values.map { it.owner to it.layer }.toSet()
        return faults.filterNot { fault ->
            fault.cause == null && fault.rule in ValueRules && fault.owner to fault.layer in told
        } + values
    }

    /** The rules that a value without a token breaks. */
    private val ValueRules: Set<String> =
        setOf(PenpotScreenRule.Tokens.name, PenpotScreenRule.Sizes.name)

    private fun checked(
        faults: List<PenpotDesignFault>,
        components: PenpotGeneratedComponents?,
        boards: List<PenpotCheckedBoard> = emptyList(),
        unfinished: Set<String> = emptySet(),
        ignored: List<PenpotCheckedBoard> = emptyList(),
        doubts: Map<String, List<String>> = emptyMap(),
        notes: Map<String, List<String>> = emptyMap(),
        changedByHand: List<PenpotHandChanges.Group> = emptyList(),
        missing: List<PenpotMissingScreen> = emptyList(),
    ): PenpotCheckedDesign {
        val (real: List<PenpotDesignFault>, consequences: List<PenpotDesignFault>) =
            faults.distinct().partition { it.cause == null }
        val failed: Set<String> = components?.violations.orEmpty().map { it.component }.toSet()
        return PenpotCheckedDesign(
            faults = real,
            consequences = consequences,
            boards = boards,
            components = (components?.generated.orEmpty() + failed).distinct().sorted(),
            unfinished = unfinished,
            ignored = ignored,
            doubts = doubts,
            notes = notes,
            changedByHand = changedByHand,
            missing = missing,
        )
    }

    private fun board(json: JsonObject, name: String): PenpotCheckedBoard {
        val file: String = json.string("file").orEmpty()
        return PenpotCheckedBoard(
            app = json.string(PenpotScreenFiles.AppKey) ?: file,
            flow = PenpotScreenFiles.flow(json),
            file = file,
            name = name,
        )
    }

    private fun JsonObject.name(): String = "${string("screen")} [${string("width")}]"

    /** The app of what is of all the screens, as the notice of the ones under construction. */
    private const val AllScreens: String = "Screens"

    /** The clicks that leave the app and don't come back: it only informs. */
    private const val LeavingNote: String =
        "Clicks that leave the app and don't come back (`@external` without a link back)"

    /** The states that no click opens: it only informs, as a state isn't always navigated to. */
    private const val ClosedStatesNote: String = "States that no click opens (`@state`)"

    /** The code isn't kept, so its strings can be of any class. */
    private val Resources = PenpotResources(packageName = "resources", className = "Res")
}

/** One line for each app, each flow and each owner with faults, as the build prints it. */
internal fun PenpotCheckedDesign.summary(): String = buildString {
    appendLine(
        "Faults: ${faults.size}. Consequences of them: ${consequences.size}. " +
            "Boards ignored, without `[wide]` or `[narrow]`: ${ignored.size}"
    )
    byApp().forEach { (app, ofApp) ->
        appendLine()
        appendLine("$app: ${ofApp.size}${of(ofApp, namesOf(app, flow = null))}")
        byFlow(ofApp).forEach { (flow, ofFlow) ->
            val indent: String = if (flow.isEmpty()) "  " else "    "
            if (flow.isNotEmpty()) {
                appendLine("  $flow: ${ofFlow.size}${of(ofFlow, namesOf(app, flow))}")
            }
            byOwner(ofFlow).forEach { (owner, ofOwner) ->
                val rules: String =
                    ofOwner
                        .groupBy { it.rule }
                        .entries
                        .sortedByDescending { it.value.size }
                        .joinToString { (rule, same) -> "$rule ${same.size}" }
                appendLine("$indent$owner${mark(owner)}: ${ofOwner.size} ($rules)")
            }
        }
    }
    if (missing.isNotEmpty()) {
        appendLine()
        appendLine("Missing screens: ${missing.size}")
    }
    if (changedByHand.isNotEmpty()) {
        appendLine()
        appendLine(HandChanges)
        changedByHand.take(ShownHandChanges).forEach { appendLine("  ${it.sentence}") }
        val others: Int = changedByHand.size - ShownHandChanges
        if (others > 0) appendLine("  And $others more, in the report")
    }
    if (notes.isEmpty()) return@buildString
    appendLine()
    appendLine("Notes, which aren't faults: what the design has and the code doesn't")
    notes.forEach { (kind, places) -> appendLine("  ${places.size}: $kind") }
}

private const val HandChanges: String =
    "Warnings: the copies change by hand what their component has"

/** The rest is only in the report, as a design can have hundreds. */
private const val ShownHandChanges: Int = 10

private fun PenpotCheckedDesign.byApp(): Map<String, List<PenpotDesignFault>> =
    faults.groupBy { it.app }.toSortedMap()

private fun byFlow(faults: List<PenpotDesignFault>): Map<String, List<PenpotDesignFault>> =
    faults.groupBy { it.flow }.toSortedMap()

private fun byOwner(faults: List<PenpotDesignFault>): Map<String, List<PenpotDesignFault>> =
    faults.groupBy { it.owner }.toSortedMap()

/** The boards of an [app], or the components, all of them or the ones of a [flow]. */
private fun PenpotCheckedDesign.namesOf(app: String, flow: String?): List<String> =
    if (app == PenpotDesignFault.Components) {
        components.filter { flow == null || PenpotComponentFiles.group(it) == flow }
    } else {
        boards.filter { it.app == app && (flow == null || it.flow == flow) }.map { it.name }
    }

/** In how many of [all] the boards, or the components, the [faults] are. */
private fun of(faults: List<PenpotDesignFault>, all: List<String>): String {
    if (all.isEmpty()) return ""
    val owners: Set<String> = faults.map { it.owner }.toSet()
    val kind: String =
        if (faults.any { it.app == PenpotDesignFault.Components }) "components" else "boards"
    return ", in ${all.count { it in owners }} of ${all.size} $kind"
}

private fun PenpotCheckedDesign.mark(owner: String): String =
    if (owner in unfinished) " @under-construction" else ""

/** Every fault, by app, flow, owner and layer, with how to fix it. */
internal fun PenpotCheckedDesign.textReport(): String = buildString {
    append(summary())
    appendLine()
    appendLine("By rule")
    faults
        .groupBy { it.rule }
        .entries
        .sortedByDescending { it.value.size }
        .forEach { (rule, list) ->
            appendLine("  $rule: ${list.size}${description(rule)?.let { ", $it" }.orEmpty()}")
        }
    byApp().forEach { (app, ofApp) ->
        byFlow(ofApp).forEach { (flow, ofFlow) ->
            appendLine()
            appendLine("# ${listOf(app, flow).filter(String::isNotEmpty).joinToString(" › ")}")
            byOwner(ofFlow).forEach { (owner, ofOwner) ->
                appendLine()
                appendLine("$owner${mark(owner)} (${ofOwner.size})")
                ofOwner
                    .groupBy { it.layer }
                    .forEach { (layer, ofLayer) ->
                        appendLine("  ${layer.joinToString(" › ").ifEmpty { "(the board)" }}")
                        ofLayer.forEach { appendLine("    - ${it.rule}: ${it.message}") }
                    }
            }
        }
    }
    if (consequences.isNotEmpty()) {
        appendLine()
        appendLine("# Consequences, which go away with the faults of their component")
        consequences
            .groupBy { it.cause.orEmpty() }
            .toSortedMap()
            .forEach { (cause, list) ->
                appendLine()
                appendLine("$cause (${list.size})")
                list.map { it.owner }.distinct().sorted().forEach { appendLine("  - $it") }
            }
    }
    section(
        "Boards ignored, as their name has no `[wide]` or `[narrow]`",
        ignored.groupBy({ it.file }, { it.name }).toSortedMap(),
    )
    section(HandChanges, changedByHand.associate { it.sentence to it.changes })
    section(MissingScreens, missingByName())
    section("Notes, which aren't faults: what the design has and the code doesn't", notes)
    section("To confirm, which aren't faults", doubts)
}

/** The title of the screens that clicks ask for and no board has. */
private const val MissingScreens: String =
    "Missing screens, which clicks say aren't drawn yet: draw each one and link its clicks"

/** The missing screens with the clicks that ask for each one; the ones without a name together. */
private fun PenpotCheckedDesign.missingByName(): Map<String, List<String>> =
    missing.filter { it.name != null }.associate { it.name.orEmpty() to it.clicks } +
        missing
            .filter { it.name == null }
            .flatMap { it.clicks }
            .let { clicks ->
                if (clicks.isEmpty()) emptyMap()
                else mapOf("Without a name, by their click" to clicks)
            }

private fun StringBuilder.section(title: String, lists: Map<String, List<String>>) {
    if (lists.isEmpty()) return
    appendLine()
    appendLine("# $title")
    lists.forEach { (name, lines) ->
        appendLine()
        appendLine("$name (${lines.size})")
        lines.forEach { appendLine("  - $it") }
    }
}

private fun description(rule: String): String? =
    PenpotScreenRule.entries.firstOrNull { it.name == rule }?.description
        ?: PenpotComponentRule.entries.firstOrNull { it.name == rule }?.description
