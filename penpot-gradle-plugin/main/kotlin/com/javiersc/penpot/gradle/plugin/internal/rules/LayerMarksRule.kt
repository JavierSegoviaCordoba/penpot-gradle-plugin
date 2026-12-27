package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScroll
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.said

/**
 * The marks in the names of the layers of a main are valid there, and a board that scrolls is a row
 * of one line.
 */
internal object LayerMarksRule : PenpotComponentCheck {

    override val id: String = "layer-marks"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.component.variants.forEach { variant ->
                if (subject.marks.scroll != null) checkScrollingRow(variant.root, "the root board")
                val ofRoot: List<String> = variant.root.layerMarks + variant.root.linkMarks
                if (ofRoot.isNotEmpty()) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the root board has ${ofRoot.joinToString(" and ") { "`${PenpotMarks.said(it)}`" }}, " +
                            "which is said in the component",
                    )
                }
                layersOf(variant.root)
                    .filter { it.layerMarks.isNotEmpty() }
                    .distinctBy { it.name to it.layerMarks }
                    .forEach { layer ->
                        val errors: List<String> = PenpotMarks.ofLayer(layer.layerMarks).errors
                        errors.forEach {
                            violation(
                                PenpotComponentRule.Annotations,
                                "the layer `${layer.name}`: $it",
                            )
                        }
                        val layerMarks: PenpotMarks = PenpotMarks.ofLayer(layer.layerMarks)
                        val scrolls: Boolean = layerMarks.scroll != null
                        val isBoard: Boolean = scrolls || layerMarks.clickable != null
                        if (errors.isEmpty() && isBoard && layer.type != "frame") {
                            val does: String = if (scrolls) "scrolls" else "is clicked"
                            violation(
                                PenpotComponentRule.Annotations,
                                "the ${layer.type} `${layer.name}` is `${PenpotMarks.said(layer.layerMarks.first())}`, " +
                                    "and only a board $does: put it in a board that says it, or " +
                                    "remove it",
                            )
                        }
                        if (errors.isEmpty() && layer.type == "frame" && scrolls) {
                            checkScrollingRow(layer, "the layer `${layer.name}`")
                        }
                    }
                layersOf(variant.root)
                    .distinctBy { it.name to it.linkMarks }
                    .flatMap { layer ->
                        PenpotMarks.ofLayer(layer.linkMarks).errors.map {
                            "the layer `${layer.name}`: $it"
                        }
                    }
                    .forEach { violation(PenpotComponentRule.Annotations, it) }
                layersOf(variant.root)
                    .filter { it.textMarks.isNotEmpty() }
                    .distinctBy { it.name to it.textMarks }
                    .flatMap { text ->
                        PenpotMarks.ofText(text.textMarks).errors.map {
                            "the text `${text.name}`: $it"
                        }
                    }
                    .forEach { violation(PenpotComponentRule.Annotations, it) }
            }
        }

    /**
     * A [board] marked with `@scroll: horizontal`, as [what] says, is a row of one line with a flex
     * layout, whose layers hug their content or have a fixed width: one that fills it would take
     * all the width that it scrolls.
     */
    private fun PenpotComponentFindings.checkScrollingRow(board: PenpotShape, what: String) {
        val mark: String = PenpotMarks.said(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)
        val isRow: Boolean = board.layout == "flex" && board.flexDirection == "row"
        when {
            !isRow ->
                violation(
                    PenpotComponentRule.Annotations,
                    "$what is `$mark`, but it isn't a row with a flex layout: make it one, " +
                        "or remove it",
                )
            board.wrap == "wrap" ->
                violation(
                    PenpotComponentRule.Annotations,
                    "$what is `$mark`, but it wraps its layers, which never go out of it: " +
                        "make it a row of one line, or remove it",
                )
            else ->
                board.children
                    .filter { it.horizontalSizing == "fill" }
                    .forEach { layer ->
                        violation(
                            PenpotComponentRule.Annotations,
                            "`${layer.name}` fills the width of $what, which is `$mark`: " +
                                "make it hug its content or give it a sizing token",
                        )
                    }
        }
    }
}
