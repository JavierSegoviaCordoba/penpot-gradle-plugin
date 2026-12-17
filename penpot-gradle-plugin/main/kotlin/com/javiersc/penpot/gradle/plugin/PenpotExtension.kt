package com.javiersc.penpot.gradle.plugin

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.file.Directory
import org.gradle.api.file.ProjectLayout
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.listProperty
import org.gradle.kotlin.dsl.mapProperty
import org.gradle.kotlin.dsl.newInstance
import org.gradle.kotlin.dsl.property

/**
 * Generates a Compose theme from the design tokens of a Penpot file.
 *
 * The tokens are committed as DTCG JSON in `common/main/penpot/tokens.json`:
 * - `updatePenpotTokens` downloads them;
 * - `checkPenpotTokens` fails, in `check`, if they differ from Penpot;
 * - `generatePenpotTokens` generates the theme into the build directory before Kotlin compiles.
 *
 * With [components], it also generates a composable per Penpot component, from the components
 * committed in `common/main/penpot/components.json`, with `updatePenpotComponents`,
 * `checkPenpotComponents` and `generatePenpotComponents`.
 *
 * Penpot needs an access token in the `PENPOT_ACCESS_TOKEN` environment variable or Gradle
 * property. Without it, the update and the check are skipped, except in CI, where they fail.
 */
public abstract class PenpotExtension
@Inject
constructor(objects: ObjectFactory, layout: ProjectLayout) {

    /** The id of the Penpot file, as in `…/workspace?file-id=<id>`. */
    public val fileId: Property<String> = objects.property()

    public fun fileId(id: String) {
        fileId.set(id)
    }

    /** The Penpot instance, `https://design.penpot.app` by default. */
    public val server: Property<String> = objects.property<String>().convention(DefaultServer)

    public fun server(url: String) {
        server.set(url)
    }

    /** The package of the generated theme, `<group>.<project name>` by default. */
    public val packageName: Property<String> = objects.property()

    public fun packageName(name: String) {
        packageName.set(name)
    }

    /** The name of the theme: `Sample` generates `SampleTheme`. The project name by default. */
    public val name: Property<String> = objects.property()

    public fun name(name: String) {
        this.name.set(name)
    }

    private val projectDirectory: Directory = layout.projectDirectory

    /** The committed tokens file, `common/main/penpot/tokens.json` by default. */
    public val tokensFile: RegularFileProperty =
        objects.fileProperty().convention(projectDirectory.file("common/main/penpot/tokens.json"))

    public fun tokensFile(path: String) {
        tokensFile.set(projectDirectory.file(path))
    }

    /**
     * The visibility of the token values. They are [Visibility.Private] by default, so other
     * modules read the tokens only through the theme.
     */
    public val tokenVisibility: Property<Visibility> =
        objects.property<Visibility>().convention(Visibility.Private)

    public fun tokenVisibility(visibility: Visibility) {
        tokenVisibility.set(visibility)
    }

    public val material3: Material3 = objects.newInstance()

    /** The theme also provides `MaterialTheme`, from the tokens that match its slots. */
    public fun material3(action: Action<Material3> = Action {}) {
        material3.isEnabled.set(true)
        action.execute(material3)
    }

    public val components: Components = objects.newInstance()

    private val componentsActions: MutableList<Action<Components>> = mutableListOf()

    /**
     * Also generates a composable per Penpot component, all of them or the ones of
     * [Components.include], but the ones of [Components.exclude], and the icons and the images of
     * the theme, the components of [Components.iconsGroup] and [Components.imagesGroup]. A
     * component that breaks a rule is not generated, and a warning says why; with
     * [Components.strict], the build fails for it.
     *
     * Calling it enables the components, and registers their tasks.
     */
    public fun components(action: Action<Components> = Action {}) {
        val wasEnabled: Boolean = components.enabled.get()
        components.enabled.set(true)
        action.execute(components)
        if (!wasEnabled) {
            componentsActions.forEach { it.execute(components) }
            componentsActions.clear()
        }
    }

    /** Runs [action] when the components are enabled, now if they already are. */
    internal fun whenComponentsEnabled(action: Action<Components>) {
        if (components.enabled.get()) action.execute(components) else componentsActions += action
    }

    public enum class Visibility(internal val keyword: String) {
        Private("private"),
        Internal("internal"),
        Public("public"),
    }

    /**
     * The tokens match Material's slots by name, as `color.on-primary` with `onPrimary` and
     * `type.display-lg` with `displayLarge`. The exceptions map the rest, by full token name.
     */
    public abstract class Material3 @Inject constructor(objects: ObjectFactory) {

        public val isEnabled: Property<Boolean> = objects.property<Boolean>().convention(false)

        public val colors: MapProperty<String, String> = objects.mapProperty()

        public val typography: MapProperty<String, String> = objects.mapProperty()

        public val shapes: MapProperty<String, String> = objects.mapProperty()

        /** `color("color.danger", slot = "error")` */
        public fun color(token: String, slot: String) {
            colors.put(token, slot)
        }

        /** `typography("type.heading", slot = "headlineMedium")` */
        public fun typography(token: String, slot: String) {
            typography.put(token, slot)
        }

        /** `shape("radius.full", slot = "extraLarge")` */
        public fun shape(token: String, slot: String) {
            shapes.put(token, slot)
        }
    }

    /** The Penpot components to generate, and where they are committed. */
    public abstract class Components
    @Inject
    constructor(objects: ObjectFactory, layout: ProjectLayout) {

        internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** If the components are generated, which `components {}` enables. */
        public val isEnabled: Provider<Boolean>
            get() = enabled

        /** The Penpot names or groups to generate; all the components if it is empty. */
        public val includes: ListProperty<String> = objects.listProperty()

        /** The Penpot names or groups not to generate nor report, as unfinished drafts. */
        public val excludes: ListProperty<String> = objects.listProperty()

        private val projectDirectory: Directory = layout.projectDirectory

        /** The committed components file, `common/main/penpot/components.json` by default. */
        public val file: RegularFileProperty =
            objects
                .fileProperty()
                .convention(projectDirectory.file("common/main/penpot/components.json"))

        /**
         * The Penpot group of the icons, the first part of the path of their components, as `Icons`
         * for `Icons / icon`. The theme has them, as `SampleTheme.icon.home`.
         */
        public val iconsGroup: Property<String> =
            objects.property<String>().convention(PenpotComponents.DefaultIconsGroup)

        /**
         * The Penpot group of the images, the first part of the path of their components, as
         * `Images` for `Images / logo`. The theme has them, as `SampleTheme.image.logo`.
         */
        public val imagesGroup: Property<String> =
            objects.property<String>().convention(PenpotComponents.DefaultImagesGroup)

        /**
         * If the build fails when a component breaks a rule, as a value without a token or a fixed
         * size, with every violation and how to fix it in Penpot. It is `false` by default: the
         * component is not generated, and a warning says why.
         */
        public val strict: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** The Penpot theme group of [material3Theme], as `Style`; none by default. */
        public val material3ThemeGroup: Property<String> = objects.property()

        /** The theme of Material 3, as `Material`; none by default. */
        public val material3Theme: Property<String> = objects.property()

        /** The marks of [customMarks], without their `@`; none by default. */
        public val customMarks: ListProperty<String> = objects.listProperty()

        /**
         * `include("Inputs / tag")` generates that component, as Penpot names it with its path, and
         * `include("Inputs")` every component of that group.
         */
        public fun include(vararg names: String) {
            includes.addAll(names.toList())
        }

        /**
         * `exclude("Charts / calendar")` doesn't generate nor report that component, and
         * `exclude("Drafts")` every component of that group, even if an `include` has it.
         */
        public fun exclude(vararg names: String) {
            excludes.addAll(names.toList())
        }

        public fun file(path: String) {
            file.set(projectDirectory.file(path))
        }

        /** `iconsGroup("Pictograms")` is the Penpot group of the icons, `Icons` by default. */
        public fun iconsGroup(name: String) {
            iconsGroup.set(name)
        }

        /** `imagesGroup("Art")` is the Penpot group of the images, `Images` by default. */
        public fun imagesGroup(name: String) {
            imagesGroup.set(name)
        }

        /**
         * `material3(themeGroup = "Style", theme = "Material")` says in which theme the components
         * marked in Penpot with `@material`, as `@material: NavigationBar`, are the official ones
         * of Material 3, with the tokens of the theme. In the other themes they are drawn as the
         * design, and the caller writes the same code in all of them.
         *
         * It adds Material 3 to the dependencies. The `penpot { material3() }` of the theme, which
         * provides `MaterialTheme`, is independent.
         */
        public fun material3(themeGroup: String, theme: String) {
            material3ThemeGroup.set(themeGroup)
            material3Theme.set(theme)
        }

        /**
         * `customMarks("heatmap")` declares a mark of the project: a component whose annotation in
         * Penpot has the line `@heatmap` is written by hand in Compose, and Penpot only has a
         * picture of it. It isn't generated nor are its layers checked, and a copy of it in another
         * component is a slot with the place and the size of the copy, as `StatsCard(heatmap = {
         * HeatMap(…) })`. A mark that isn't declared is a violation.
         */
        public fun customMarks(vararg names: String) {
            customMarks.addAll(names.toList())
        }

        /** `strict()` fails the build when a component breaks a rule. */
        public fun strict(value: Boolean = true) {
            strict.set(value)
        }
    }

    public companion object {
        public const val NAME: String = "penpot"

        /** The Penpot instance that [server] uses by default. */
        public const val DefaultServer: String = "https://design.penpot.app"
    }
}
