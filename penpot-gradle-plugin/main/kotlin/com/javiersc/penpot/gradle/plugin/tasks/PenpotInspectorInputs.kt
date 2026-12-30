package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import com.javiersc.penpot.gradle.plugin.PenpotInspector
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorConfig
import com.javiersc.penpot.gradle.plugin.internal.inspector.PenpotInspectorPieces
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional

/**
 * What the code of the inspector of the design depends on. What it links to is only there if the
 * build has it, so a change of it doesn't generate again the code of the other ones.
 */
public interface PenpotInspectorInputs {

    /** If the code has `PenpotInspector`. */
    @get:Input public val enabled: Property<Boolean>

    /** If it is the whole inspector, and not only the call that draws the app. */
    @get:Input public val active: Property<Boolean>

    /** The Penpot instance of its links. */
    @get:Input @get:Optional public val server: Property<String>

    /** The address of Storybook, or none. */
    @get:Input @get:Optional public val storybook: Property<String>

    /** The repository of GitHub of the issues, as `john-doe/shop`, or none. */
    @get:Input @get:Optional public val repository: Property<String>

    /** The template of the issues, or none. */
    @get:Input @get:Optional public val template: Property<String>
}

/** What it links to, or null in a build without it. It has no stories if [hasStories] is false. */
internal fun PenpotInspectorInputs.config(hasStories: Boolean): PenpotInspectorConfig? =
    if (!active.get()) null
    else
        PenpotInspectorConfig(
            server = server.get(),
            storybook = storybook.orNull?.takeIf { hasStories },
            repository = repository.orNull,
            template = template.orNull,
        )

/** Takes what `penpot { inspector { } }` says in [extension]. */
internal fun PenpotInspectorInputs.set(extension: PenpotExtension) {
    val inspector: PenpotInspector = extension.inspector
    val isInCode: Provider<Boolean> =
        inspector.isEnabled.zip(inspector.isActive) { enabled, active -> enabled && active }
    fun Property<String>.setInCode(value: Provider<String>) {
        set(isInCode.filter { it }.flatMap { value })
    }
    enabled.set(inspector.isEnabled)
    active.set(isInCode)
    server.setInCode(extension.server)
    storybook.setInCode(inspector.storybook)
    repository.setInCode(inspector.repository)
    template.setInCode(inspector.template)
}

/** What the links of the inspector of [pieces] lack, whose components are stories or not. */
internal fun PenpotInspectorInputs.warnings(
    hasStories: Boolean,
    pieces: PenpotInspectorPieces,
): List<String> {
    if (!storybook.isPresent) return emptyList()
    if (!hasStories) {
        return listOf(
            "the inspector has no links to Storybook, as the components aren't stories: apply " +
                "the plugin `com.javiersc.storybook`, without `storybook(false)`"
        )
    }
    val lacking: List<String> =
        pieces.components.filter { it.storybook == null }.map { it.function }.sorted()
    if (lacking.isEmpty()) return emptyList()
    return listOf(
        "the inspector has no link to Storybook in ${lacking.joinToString()}, as only the " +
            "components in a group of Penpot have a known place there"
    )
}
