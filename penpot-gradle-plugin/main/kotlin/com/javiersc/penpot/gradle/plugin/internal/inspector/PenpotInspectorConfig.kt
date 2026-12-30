package com.javiersc.penpot.gradle.plugin.internal.inspector

/** What the inspector of the design links to, in a build that has it. */
internal data class PenpotInspectorConfig(
    /** The Penpot instance of the design. */
    val server: String,
    /** The address of Storybook, null if the components aren't in it. */
    val storybook: String? = null,
    /** The repository of GitHub of the issues, as `john-doe/shop`, null without issues. */
    val repository: String? = null,
    /** The template of the issues, null without one. */
    val template: String? = null,
)
