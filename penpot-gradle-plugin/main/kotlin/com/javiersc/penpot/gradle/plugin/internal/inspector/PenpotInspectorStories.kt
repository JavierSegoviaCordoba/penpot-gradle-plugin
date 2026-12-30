package com.javiersc.penpot.gradle.plugin.internal.inspector

import com.javiersc.penpot.gradle.plugin.internal.storyGroup

/**
 * The address of the story of a component in the Storybook of the plugin `com.javiersc.storybook`.
 * Its place there is `Components/<group>/<composable>`, and its only export is `Story`.
 */
internal object PenpotInspectorStories {

    /**
     * The story of the composable [function] of the [component] of Penpot, or null if it has no
     * group: then its place is the one of its package among the ones of all the stories, which only
     * that plugin knows.
     */
    fun address(storybook: String, component: String, function: String): String? {
        val group: String =
            storyGroup(component).ifEmpty {
                return null
            }
        val id: String = slug("Components/$group/$function") + "--story"
        return "${storybook.trimEnd('/')}/?path=/story/$id"
    }

    /** A title as Storybook has it in its ids: its signs are `-`, never two together. */
    private fun slug(title: String): String =
        title.lowercase().replace(Signs, "-").replace(Regex("-+"), "-").trim('-')

    /** The signs that `sanitize` of Storybook changes: any other letter stays, as `ñ`. */
    private val Signs: Regex = Regex("""[ ’–—―′¿'`~!@#$%^&*()_|+\-=?;:",.<>{}\[\]\\/]""")
}
