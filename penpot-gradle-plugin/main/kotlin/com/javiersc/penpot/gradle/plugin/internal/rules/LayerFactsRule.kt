package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.copyErrors
import com.javiersc.penpot.gradle.plugin.internal.layerErrors

/**
 * What the layers of a main say can be done there, and a board that scrolls is a row of one line.
 */
internal object LayerFactsRule : PenpotComponentCheck {

    override val id: String = "layer-facts"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.component.variants.forEach { variant ->
                if (subject.facts.scrolls) checkScrollingRow(variant.root, "the root board")
                layersOf(variant.root)
                    .filter { !it.facts.isEmpty }
                    .distinctBy { it.name to it.facts }
                    .forEach { checkLayer(it) }
            }
        }

    private fun PenpotComponentFindings.checkLayer(layer: PenpotShape) {
        val errors: List<String> =
            if (layer.component == null) layer.facts.layerErrors() else layer.facts.copyErrors()
        errors.forEach {
            violation(PenpotComponentRule.Blueprint, "the layer `${layer.name}`: $it")
        }
        if (errors.isNotEmpty()) return
        // A copy says it of what its component draws
        if (layer.component != null) return
        val ofBoard: PenpotFact =
            layer.facts.all.firstOrNull { it is PenpotFact.Scrolls || it is PenpotFact.Click }
                ?: return
        if (layer.type != "frame") {
            val does: String = if (layer.facts.scrolls) "scrolls" else "is clicked"
            violation(
                PenpotComponentRule.Blueprint,
                "the ${layer.type} `${layer.name}` is `${ofBoard.said}`, and only a board " +
                    "$does: put it in a board that says it, or remove it",
            )
        } else if (layer.facts.scrolls) {
            checkScrollingRow(layer, "the layer `${layer.name}`")
        }
    }

    /**
     * A [board] that scrolls, as [what] says, is a row of one line with a flex layout, whose layers
     * hug their content or have a fixed width: one that fills it would take all the width that it
     * scrolls.
     */
    private fun PenpotComponentFindings.checkScrollingRow(board: PenpotShape, what: String) {
        val written: String = PenpotFact.Scrolls.said
        val isRow: Boolean = board.layout == "flex" && board.flexDirection == "row"
        when {
            !isRow ->
                violation(
                    PenpotComponentRule.Blueprint,
                    "$what is `$written`, but it isn't a row with a flex layout: make it one, " +
                        "or remove it",
                )
            board.wrap == "wrap" ->
                violation(
                    PenpotComponentRule.Blueprint,
                    "$what is `$written`, but it wraps its layers, which never go out of it: " +
                        "make it a row of one line, or remove it",
                )
            else ->
                board.children
                    .filter { it.horizontalSizing == "fill" }
                    .forEach { layer ->
                        violation(
                            PenpotComponentRule.Blueprint,
                            "`${layer.name}` fills the width of $what, which is `$written`: " +
                                "make it hug its content or give it a sizing token",
                        )
                    }
        }
    }
}
