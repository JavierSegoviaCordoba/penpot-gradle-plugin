package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGroups
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** What the component of a [copy] is, which says what its own click means. */
internal class BlueprintCopied(
    private val copy: BlueprintLayer,
    private val reader: BlueprintReader,
) {
    private val component: JsonObject? =
        copy.component?.let { id -> reader.component(id, copy.file) }

    val isField: Boolean = reader.see(copy).findInherited<BlueprintField>() != null

    /** The copy has a link of its own in the prototype. */
    val hasOwnLink: Boolean =
        copy.json.objects("interactions").any { it.string("eventType") == "click" }

    /** If it is an icon or an image, by the groups of the [drawings]. */
    fun isDrawing(drawings: PenpotDrawingGroups): Boolean =
        drawings.of(component?.string("path").orEmpty()) in
            setOf(PenpotComponents.DefaultIconsGroup, PenpotComponents.DefaultImagesGroup)
}
