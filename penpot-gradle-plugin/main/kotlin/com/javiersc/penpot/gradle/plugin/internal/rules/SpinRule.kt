package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.RadiusKeys

/** What turns is seen turning. */
internal object SpinRule : PenpotComponentCheck {

    override val id: String = "spin"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val written: String = "effects.spins"
            subject.component.variants
                .flatMap { variant ->
                    listOfNotNull(variant.root.takeIf { subject.facts.spins }) +
                        layersOf(variant.root).filter {
                            it.component == null && it.facts.spins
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
                        PenpotComponentRule.Blueprint,
                        "`$layer` is `$written`, and it is a circle of one color, which looks the " +
                            "same while it turns: draw an arc, as an icon, and say it there",
                    )
                }
        }
}
