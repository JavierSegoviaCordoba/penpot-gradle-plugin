package com.javiersc.penpot.gradle.plugin

import java.io.Serializable
import javax.inject.Inject
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.kotlin.dsl.mapProperty
import org.gradle.kotlin.dsl.property
import org.gradle.kotlin.dsl.setProperty

/**
 * The tokens match Material's slots by name, as `color.on-primary` with `onPrimary` and
 * `type.display-lg` with `displayLarge`. The exceptions map the rest, by full token name.
 */
public abstract class PenpotMaterial3 @Inject constructor(objects: ObjectFactory) {

    public val isEnabled: Property<Boolean> = objects.property<Boolean>().convention(false)

    public val colors: MapProperty<String, String> = objects.mapProperty()

    public val typography: MapProperty<String, String> = objects.mapProperty()

    public val shapes: MapProperty<String, String> = objects.mapProperty()

    /** The dark themes of each theme group: see [dark]. */
    public val darkThemes: SetProperty<PenpotDarkTheme> = objects.setProperty()

    /** If no theme is dark: see [withoutDark]. */
    public val isWithoutDark: Property<Boolean> = objects.property<Boolean>().convention(false)

    /**
     * `dark(group = "Mode", theme = "Night")`: the slots that the design doesn't have take the dark
     * colors of Material in that theme, and the light ones in the others. A design with several
     * themes that doesn't have all the slots needs it, or [withoutDark].
     */
    public fun dark(group: String, theme: String) {
        darkThemes.add(PenpotDarkTheme(group = group, theme = theme))
    }

    /** The slots that the design doesn't have take the light colors of Material. */
    public fun withoutDark() {
        isWithoutDark.set(true)
    }

    /** `color("color.danger", slot = "error")` */
    public fun color(token: String, slot: String) {
        colors.put(token, slot)
    }

    /** `typography("typography.heading", slot = "headlineMedium")` */
    public fun typography(token: String, slot: String) {
        typography.put(token, slot)
    }

    /** `shape("radius.full", slot = "extraLarge")` */
    public fun shape(token: String, slot: String) {
        shapes.put(token, slot)
    }
}

/** The [theme] of a theme [group] of Penpot that is dark. */
public data class PenpotDarkTheme(val group: String, val theme: String) : Serializable
