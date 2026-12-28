package com.javiersc.penpot.gradle.plugin

import org.gradle.api.provider.Property

/** The gallery of the design in a project with Storytale. */
public interface PenpotGallery {

    /**
     * If the gallery has a story for each component, icon, image and kind of token of the design.
     * On by default: it needs `components`.
     */
    public val gallery: Property<Boolean>

    public fun gallery(enabled: Boolean) {
        gallery.set(enabled)
    }
}
