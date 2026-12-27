package com.javiersc.penpot.gradle.plugin.internal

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
    if (owner in unfinished) " (under construction)" else ""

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
