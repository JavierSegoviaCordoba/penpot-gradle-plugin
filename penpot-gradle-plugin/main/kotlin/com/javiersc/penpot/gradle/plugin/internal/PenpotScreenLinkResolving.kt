package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotBoardLinksSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotClickSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotItemClickSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotLinkSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotMissingClickSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.check
import kotlinx.serialization.json.JsonObject

/** Reports the links of the layers that aren't clicks of copies, which go nowhere. */
internal fun PenpotScreenWriter.unconsumed(board: JsonObject) {
    val subject = PenpotBoardLinksSubject(label, board, consumed)
    generator.violations += PenpotRules.linkMarks.check(subject)
    generator.mismatches += PenpotRules.lostLinks.check(subject)
}

/** The link of a click is the same in every board with the click, and goes to a screen. */
internal fun PenpotScreenWriter.checkLinks(screens: Set<String>) {
    for ((key: String, byWidth: Map<String, PenpotClickLink>) in checkedLinks) {
        val path: List<String> = checkedLeaves[key]?.layers.orEmpty()
        generator.violations +=
            PenpotRules.links.check(
                PenpotLinkSubject(
                    name,
                    path,
                    byWidth,
                    checkedClicks[key].orEmpty(),
                    screens,
                )
            )
    }
}

/**
 * The link of each click of the boards that are generated: see [checkLinks]. A click that has
 * neither a link nor a mark is a fault, and one with a mark says what it is instead.
 */
internal fun PenpotScreenWriter.resolveLinks(screens: Set<String>) {
    for ((key: String, clickWidths: Set<String>) in clicksByWidth) {
        val byWidth: Map<String, PenpotClickLink> = linksByWidth[key].orEmpty()
        val marks: Map<String, PenpotClickMark?> = marksByWidth[key].orEmpty()
        val leaf: ScreenLeaf = leaves[key] ?: continue
        val where: String = "`${leaf.layers.joinToString(" › ")}`"
        val local: String = names.getValue(key)
        val markers: Map<String, PenpotClickMark> =
            marks.mapNotNull { (width, marker) -> marker?.let { width to it } }.toMap()
        val click =
            PenpotClickSubject(
                screen = name,
                layers = leaf.layers,
                clickWidths = clickWidths,
                links = byWidth,
                markers = markers,
                hasMarks = marks.isNotEmpty(),
                isChoice = key in choiceClicks,
                hasOverlays = kinds.isNotEmpty(),
            )
        if (markers.isNotEmpty()) {
            if (!checkMarkers(click)) continue
        } else if (byWidth.isEmpty()) {
            generator.warnings += PenpotRules.clickWarnings.check(click)
            val faults: List<PenpotScreenViolation> = PenpotRules.clicks.check(click)
            if (faults.isNotEmpty()) {
                generator.unlinked +=
                    "$name: $where `$local` (${clickWidths.joinToString(" ") { "[$it]" }})"
                generator.violations += faults
            }
            continue
        }
        if (byWidth.isEmpty()) continue
        val linkSubject = PenpotLinkSubject(name, leaf.layers, byWidth, clickWidths, screens)
        if (PenpotRules.links.check(linkSubject).isNotEmpty()) continue
        val link: PenpotClickLink = byWidth.values.first()
        if (link.screen != null && link.screen !in generator.routes) {
            generator.warnings +=
                "$name: $where links to `${link.screen}`, which has no sample, so its sample goes nowhere"
        }
        generator.links += "$name: $where → $link (${byWidth.keys.joinToString(" ") { "[$it]" }})"
        resolved[key] = link
        resolvedWidths[key] = byWidth.keys.toList()
    }
}

/**
 * What a marked click does, once its marks are right: it reports the screens that aren't drawn and
 * the clicks that leave without coming back. False if the click has no link to follow.
 */
internal fun PenpotScreenWriter.checkMarkers(click: PenpotClickSubject): Boolean {
    val wrong: List<PenpotScreenViolation> = PenpotRules.clickMarks.check(click)
    if (wrong.isNotEmpty()) {
        generator.violations += wrong
        return false
    }
    val marker: PenpotClickMark = click.markers.values.first()
    val place = "$name: ${click.where}"
    when (marker.kind) {
        PenpotClickKind.Missing -> {
            reportMissing(marker.text, place)
            generator.violations +=
                PenpotRules.missingScreens.check(
                    PenpotMissingClickSubject(
                        screen = name,
                        layers = click.layers,
                        marker = marker,
                        what = "${click.where} ",
                        allowsMissing = generator.allowsMissing,
                    )
                )
            return false
        }
        PenpotClickKind.External -> {
            if (click.links.isNotEmpty()) return true
            generator.leaving += "$place → `${marker.text}`"
            return false
        }
        PenpotClickKind.Action -> return false
    }
}

/** Keeps a click that asks for a screen that isn't drawn, to say it in the report. */
internal fun PenpotScreenWriter.reportMissing(screen: String?, click: String) {
    if (screen == null) generator.missingClicks += null to click
    else generator.missingClicks += screen to click
}

/**
 * The clicks of the items of the lists, whose callbacks are the ones of the caller: each one has a
 * link or a mark of its own, and nothing is taken from the items next to it. Tabs where none has
 * one are the options of a choice, as the two of a segmented control, and they are told in the
 * report.
 */
internal fun PenpotScreenWriter.resolveItemClicks() {
    val choices: Set<List<String>> =
        itemClicks
            .groupBy { it.layers }
            .filterValues { items -> items.all { it.isTab && !it.isAnswered } }
            .keys
    choices.forEach { layers -> generator.tabChoices += "$name: `${layers.joinToString(" › ")}`" }
    for (click: PenpotItemClick in itemClicks) {
        if (click.layers in choices) continue
        val where = "`${click.layers.joinToString(" › ")}`"
        val item: String = click.text?.let { " `$it`" }.orEmpty()
        val place = "$name: $where$item"
        val marker: PenpotClickMark? = click.marker
        val faults: List<PenpotScreenViolation> =
            PenpotRules.itemClicks.check(PenpotItemClickSubject(name, click))
        generator.violations += faults
        when {
            marker == null && !click.marked && !click.hasLink ->
                generator.unlinked += "$name: the item$item of $where"
            // With a fault, the mark isn't followed
            marker == null || faults.isNotEmpty() -> Unit
            marker.kind == PenpotClickKind.Missing -> {
                reportMissing(marker.text, place)
                generator.violations +=
                    PenpotRules.missingScreens.check(
                        PenpotMissingClickSubject(
                            screen = name,
                            layers = click.layers,
                            marker = marker,
                            what = "$where, the item$item, ",
                            allowsMissing = generator.allowsMissing,
                        )
                    )
            }
            marker.kind == PenpotClickKind.External && !click.hasLink ->
                generator.leaving += "$place → `${marker.text}`"
            else -> Unit
        }
    }
}

/** Reports the links of the items, and the ones that their sample doesn't have. */
internal fun PenpotScreenWriter.resolveItemLinks(screens: Set<String>) {
    for ((key: String, byWidth: Map<String, List<PenpotClickLink>>) in itemLinksByWidth) {
        val list: String = leaves[key]?.path.orEmpty().joinToString(" › ")
        byWidth.values.flatten().distinct().forEach { link ->
            val item: String = link.text?.let { " `$it`" }.orEmpty()
            val widths: String =
                byWidth.filterValues { link in it }.keys.joinToString(" ") { "[$it]" }
            generator.links += "$name: the item$item of `$list` → $link ($widths)"
        }
        val where = "$name: the items of `$list`"
        val sample: List<PenpotClickLink> = sampleItemLinks(key)
        val other: List<String> = byWidth.filterValues { it != sample }.keys.toList()
        if (other.isNotEmpty()) {
            generator.warnings +=
                "$where have other links in `[${other.first()}]` than in " +
                    "`[${byWidth.keys.first()}]`, and their sample has the ones of the last one"
        }
        sample
            .mapNotNull { it.screen }
            .distinct()
            .forEach { screen ->
                when (screen) {
                    !in screens ->
                        generator.warnings += "$where link to ${PenpotOverlayKind.unnamed(screen)}"
                    !in generator.routes ->
                        generator.warnings +=
                            "$where link to `$screen`, which has no sample, so their sample goes nowhere"
                    else -> Unit
                }
            }
    }
}

/** The links of the sample of the screen: from its route, by text, to a route or back. */
internal fun PenpotScreenWriter.graph(): List<ScreenGraphLink> {
    fun of(link: PenpotClickLink, widths: List<String>): ScreenGraphLink? =
        if (link.screen == null) ScreenGraphLink(function, link.text, null, widths)
        else generator.routes[link.screen]?.let { ScreenGraphLink(function, link.text, it, widths) }
    val clicks: List<ScreenGraphLink> = resolved.mapNotNull { (key, link) ->
        of(link, resolvedWidths[key].orEmpty())
    }
    val items: List<ScreenGraphLink> = itemLinksByWidth.flatMap { (key, byWidth) ->
        val sample: List<PenpotClickLink> = sampleItemLinks(key)
        val widths: List<String> = byWidth.filterValues { it == sample }.keys.toList()
        sample.distinct().mapNotNull { of(it, widths) }
    }
    return clicks + items
}

/** The call of the sample for a click that goes to [screen], or back; null without a sample. */
internal fun PenpotScreenWriter.linkCall(screen: String?): String? =
    if (screen == null) "back()"
    else generator.routes[screen]?.let { "navigate(PenpotScreenRoutes.$it)" }

/**
 * The class of the actions of the clicks that go somewhere, `HomeScreenActions`, which
 * `PenpotScreensNavigation` takes, or null if no click goes anywhere. Each one is a `suspend () ->
 * Boolean` that is true by default: the click goes where the design links when it returns true, and
 * stays when it returns false.
 */
internal fun PenpotScreenWriter.actions(): String? {
    if (linkCalls.isEmpty()) return null
    return buildString {
        append(
            "/**\n * The actions of the clicks of [$function] that the prototype of the design links, for\n" +
                " * [PenpotScreensNavigation]: a click runs its action, ignoring the other clicks until it\n" +
                " * ends, and goes where the design links if it returns true, or stays if it returns false.\n" +
                " * By default they return true, so the clicks go there at once.\n */\n"
        )
        append("internal class ${function}Actions(\n")
        linkCalls.keys.forEach { key ->
            val leaf: ScreenLeaf = leaves.getValue(key)
            val link: PenpotClickLink = resolved.getValue(key)
            val where: String = link.screen?.let { "it goes to the screen `$it`" } ?: "it goes back"
            append("    /** ${describe(leaf).removeSuffix(".")}: $where. */\n")
            append("    val ${names.getValue(key)}: suspend () -> Boolean = { true },\n")
        }
        append(")\n")
    }
}
