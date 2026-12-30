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
    /** The properties of the layers whose value has no token, if it is what is wrong. */
    val withoutToken: Set<PenpotLayerProperty> = emptySet(),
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
    /** The boards under construction, which are checked whole too. */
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
                    layers.flatMap { raw ->
                        PenpotRawValues.faults(raw.values, hints).map {
                            VariantFault(
                                layer = raw.layer,
                                message = it.message,
                                withoutToken = PenpotLayerProperty(raw.id, it.property),
                            )
                        }
                    }
                }
                values += ofVariants(component, messages, PenpotComponentRule.Tokens)
            }
            design.ignoredLimits.forEach { (component, variants) ->
                val faults = variants.mapValues { (_, layers) ->
                    layers.map { (layer, message) -> VariantFault(layer, message) }
                }
                limits += ofVariants(component, faults, PenpotComponentRule.Sizes)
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
        (generated.faults + generated.mismatches).forEach {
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
            PenpotRawValues.read(json).forEach { raw ->
                val layer: List<String> = raw.layer
                PenpotRawValues.faults(raw.values, design.hints).forEach { fault ->
                    values +=
                        PenpotDesignFault(
                            app = board.app,
                            flow = board.flow,
                            owner = board.name,
                            layer = layer,
                            rule = PenpotScreenRule.Tokens.name,
                            message = "`${layer.lastOrNull() ?: board.name}`: ${fault.message}",
                            withoutToken = setOf(PenpotLayerProperty(raw.id, fault.property)),
                        )
                }
                PenpotRawValues.scrolled(raw.values).forEach {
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
                screenBoards.filter { it.facts.isUnderConstruction }.map { it.name() }.toSet(),
            ignored =
                root.objects(PenpotScreensExtractor.IgnoredKey).map {
                    board(
                        json = JsonObject(it + ("screen" to JsonPrimitive(it.string("board")))),
                        name = "${it.string("page")} › ${it.string("board")}",
                    )
                },
            doubts =
                mapOf(
                        "Layers with many texts, which are strings: say if they are fixed or data" to
                            strings?.review.orEmpty(),
                        "Texts of lists, which are data: say that they are fixed if they are options" to
                            strings?.lists.orEmpty(),
                        "Strings that look like a name: say that they are data if they are" to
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

    /** What is wrong in a [layer] of a variant. */
    private class VariantFault(
        val layer: List<String>,
        val message: String,
        val withoutToken: PenpotLayerProperty? = null,
    )

    /** The faults with the messages of the layers of a [component], by its [variants]. */
    private fun ofVariants(
        component: String,
        variants: Map<String, List<VariantFault>>,
        rule: PenpotComponentRule,
    ): List<PenpotDesignFault> {
        val found: List<Pair<String, VariantFault>> = variants.flatMap { (label, faults) ->
            faults.map { "`$label`" to it }
        }
        val same: Map<Pair<List<String>, String>, List<Pair<String, VariantFault>>> =
            found.groupBy { (_, fault) ->
                fault.layer to fault.message
            }
        return same.map { (value, faults) ->
            val (layer: List<String>, message: String) = value
            val labels: List<String> = faults.map { it.first }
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
                withoutToken = faults.mapNotNull { it.second.withoutToken }.toSet(),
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
        "Clicks that leave the app and don't come back (`click.outside` without its `back`)"

    /** The states that no click opens: it only informs, as a state isn't always navigated to. */
    private const val ClosedStatesNote: String = "States that no click opens (`screen.state`)"

    /** The code isn't kept, so its strings can be of any class. */
    private val Resources = PenpotResources(packageName = "resources", className = "Res")
}
