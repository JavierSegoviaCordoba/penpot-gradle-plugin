package com.javiersc.penpot.gradle.plugin

import org.gradle.api.provider.Property

/** The design in Storybook, in a project with the plugin `com.javiersc.storybook`. */
public interface PenpotStorybook {

    /**
     * If each generated component is a story of Storybook, in the folder of its Penpot group. On by
     * default.
     */
    public val storybook: Property<Boolean>

    public fun storybook(enabled: Boolean) {
        storybook.set(enabled)
    }
}
