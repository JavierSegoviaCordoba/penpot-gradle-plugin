package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.RadiusKeys
import com.javiersc.penpot.gradle.plugin.internal.said

/** What turns is seen turning. */
internal object SpinRule : PenpotComponentCheck {

    override val id: String = "spin"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val mark: String = PenpotMarks.said(PenpotMarks.Spin)
            subject.component.variants
                .flatMap { variant ->
                    listOfNotNull(variant.root.takeIf { subject.marks.spins }) +
                        layersOf(variant.root).filter {
                            it.component == null && PenpotMarks.ofLayer(it.layerMarks).spins
                        }
                }
                .filter { layer ->
                    val radius: Double = minOf(layer.width, layer.height) / 2
                    val isRound: Boolean =
                        layer.width == layer.height &&
                            (layer.type == "circle" ||
                                RadiusKeys.all { (layer.radius[it] ?: 0.0) >= radius })
                    isRound &&
                        layer.children.isEmpty() &&
                        layer.fills.none { "gradient" in it || "image" in it }
                }
                .map { it.name.trim() }
                .distinct()
                .forEach { layer ->
                    violation(
                        PenpotComponentRule.Annotations,
                        "`$layer` is `$mark`, and it is a circle of one color, which looks the " +
                            "same while it turns: draw an arc, as an icon, and say it there",
                    )
                }
        }
}
