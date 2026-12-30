package com.javiersc.penpot.gradle.plugin

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.penpotFlag
import com.javiersc.penpot.gradle.plugin.internal.penpotStrict
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.kotlin.dsl.listProperty
import org.gradle.kotlin.dsl.mapProperty
import org.gradle.kotlin.dsl.newInstance
import org.gradle.kotlin.dsl.property

/**
 * Generates a Compose theme from the design tokens of a Penpot file, with [components] also a
 * composable per Penpot component, and with [screens] a composable per screen of other Penpot
 * files, which calls the ones of the components.
 *
 * Penpot has the design, and nothing of it is committed: `penpotDownload` downloads it into the
 * build directory, `penpotGenerate` generates its code before Kotlin compiles, and, with [testing],
 * `penpotTest` compares what Compose draws with Penpot in `check`.
 *
 * Penpot needs an access token in the `PENPOT_ACCESS_TOKEN` environment variable or Gradle
 * property. Without it, or without a connection, the design is the last one that was downloaded.
 */
public abstract class PenpotExtension
@Inject
constructor(objects: ObjectFactory, providers: ProviderFactory) :
    PenpotStorybook, PenpotInspection {

    override val storybook: Property<Boolean> = objects.property<Boolean>().convention(true)

    override val inspector: PenpotInspector = objects.newInstance()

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

    /**
     * The version of the design, by its name in Penpot, as `1.4.0` for the one that `penpotTag`
     * makes: all the Penpot files as they were then, downloaded only once. The Gradle property
     * `penpot.version` by default, and without it, the design as it is now.
     */
    public val version: Property<String> =
        objects.property<String>().convention(providers.gradleProperty(VersionProperty))

    public fun version(name: String) {
        version.set(name)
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

    /**
     * Also generates a composable per Penpot component, all of them or the ones of
     * [Components.include], but the ones of [Components.exclude], and the icons and the images of
     * the theme, the components of [Components.iconsGroup] and [Components.imagesGroup]. A
     * component that breaks a rule fails the build, unless [Components.strict] is `false`: it is
     * not generated then, and a warning says why.
     *
     * Calling it enables the components.
     */
    public fun components(action: Action<Components> = Action {}) {
        components.enabled.set(true)
        action.execute(components)
    }

    public val screens: Screens = objects.newInstance()

    /**
     * Also generates a composable per screen of the Penpot files of [Screens.files]: the boards
     * named with the suffix `[narrow]` or `[wide]`, whose layers are copies of the components of
     * this file. A screen that breaks a rule fails the build, unless [Screens.strict] is `false`: a
     * box takes the place of what is wrong then, and a warning says why.
     *
     * Calling it enables the screens and the components, which they call.
     */
    public fun screens(action: Action<Screens> = Action {}) {
        components()
        screens.enabled.set(true)
        action.execute(screens)
    }

    public val testing: Testing = objects.newInstance()

    private val testingActions: MutableList<Action<Testing>> = mutableListOf()

    /**
     * Also compares what Compose draws with Penpot, in `penpotTest`: each state of each component
     * of [Testing.components], each icon and image of [Testing.assets], and each board of
     * [Testing.screens]. Their data is the one of the design, so nobody writes a sample. They draw
     * with Compose for web in Node, with the same pixels in every system.
     *
     * Calling it enables the components, and registers the tasks of the tests.
     */
    public fun testing(action: Action<Testing> = Action {}) {
        components()
        val wasEnabled: Boolean = testing.enabled.get()
        testing.enabled.set(true)
        action.execute(testing)
        if (!wasEnabled) {
            testingActions.forEach { it.execute(testing) }
            testingActions.clear()
        }
    }

    /** Runs [action] when the tests are enabled, now if they already are. */
    internal fun whenTestingEnabled(action: Action<Testing>) {
        if (testing.enabled.get()) action.execute(testing) else testingActions += action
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

        /** `typography("typography.heading", slot = "headlineMedium")` */
        public fun typography(token: String, slot: String) {
            typography.put(token, slot)
        }

        /** `shape("radius.full", slot = "extraLarge")` */
        public fun shape(token: String, slot: String) {
            shapes.put(token, slot)
        }
    }

    /** The screenshot tests of the design: which ones there are, and how they compare. */
    public abstract class Testing @Inject constructor(objects: ObjectFactory) {

        internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** If there are screenshot tests, which `testing {}` enables. */
        public val isEnabled: Provider<Boolean>
            get() = enabled

        internal val hasComponents: Property<Boolean> =
            objects.property<Boolean>().convention(false)

        internal val hasAssets: Property<Boolean> = objects.property<Boolean>().convention(false)

        internal val hasScreens: Property<Boolean> = objects.property<Boolean>().convention(false)

        internal val hasTokens: Property<Boolean> = objects.property<Boolean>().convention(false)

        /**
         * Tests each typography, shadow, radius and border of the tokens alone, and the colors in
         * sheets. It needs the [background].
         */
        public fun tokens() {
            hasTokens.set(true)
        }

        /** Tests each state of each generated component. */
        public fun components() {
            hasComponents.set(true)
        }

        /** Tests each icon and each image of the theme. */
        public fun assets() {
            hasAssets.set(true)
        }

        /** Tests each board of the generated screens, which `screens {}` generates. */
        public fun screens() {
            hasScreens.set(true)
        }

        /**
         * The composable that the tests draw in, which gives the theme its fonts and paints its
         * background, as `com.example.design.TestTheme`: `fun TestTheme(content: @Composable () ->
         * Unit)`. The generated theme by default, if it needs no fonts.
         */
        public val theme: Property<String> = objects.property()

        public fun theme(name: String) {
            theme.set(name)
        }

        /**
         * The theme groups of Penpot whose other themes are compared too, as `Mode` for its `Dark`:
         * each one with the rest as in the default theme. Only the default one without them. The
         * composable of [theme] needs a parameter for each group, as `mode: SampleMode`.
         */
        public val themes: ListProperty<String> = objects.listProperty()

        public fun themes(vararg groups: String) {
            themes.addAll(*groups)
        }

        /**
         * The color token of the background that [theme] paints, as `color.background`, which is
         * around the components in their pictures; white without it.
         */
        public val background: Property<String> = objects.property()

        public fun background(token: String) {
            background.set(token)
        }

        /** The part of the pixels that can be different, 0.0002 by default, the 0.02 %. */
        public val threshold: Property<Double> = objects.property<Double>().convention(0.0002)

        public fun threshold(value: Double) {
            threshold.set(value)
        }

        /** The scale of the pictures of the components and the assets, 2 by default. */
        public val scale: Property<Double> = objects.property<Double>().convention(2.0)

        public fun scale(value: Double) {
            scale.set(value)
        }
    }

    /** The Penpot components to generate. */
    public abstract class Components
    @Inject
    constructor(objects: ObjectFactory, providers: ProviderFactory) {

        internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** If the components are generated, which `components {}` enables. */
        public val isEnabled: Provider<Boolean>
            get() = enabled

        /** The Penpot names or groups to generate; all the components if it is empty. */
        public val includes: ListProperty<String> = objects.listProperty()

        /** The Penpot names or groups not to generate nor report, as unfinished drafts. */
        public val excludes: ListProperty<String> = objects.listProperty()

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
         * size, with every violation and how to fix it in Penpot. It is `true` by default. With
         * `false`, or for one build with `-Ppenpot.boxes=true`, a warning says why, and the screens
         * draw a box with its name.
         */
        public val strict: Property<Boolean> = objects.penpotStrict(providers)

        /**
         * If a copy can change by hand what its component has: a style, a margin or an alignment.
         * It is `true` by default: the code has the styles, and `penpotCheck` warns of them, with
         * how many copies change each one. With `false` it fails for them, for a design whose
         * components have all of it, in themselves or in a variant.
         */
        public val allowsHandChanges: Property<Boolean> =
            objects.property<Boolean>().convention(true)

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

        /** `strict(false)` draws a box in the place of a component that breaks a rule. */
        public fun strict(value: Boolean = true) {
            strict.set(value)
        }
    }

    /** The Penpot files of the screens. */
    public abstract class Screens
    @Inject
    constructor(objects: ObjectFactory, providers: ProviderFactory) {

        internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** If the screens are generated, which `screens {}` enables. */
        public val isEnabled: Provider<Boolean>
            get() = enabled

        /**
         * The Penpot files with the screens, as one with the wide boards and another one with the
         * narrow ones. A screen can have its boards in different files.
         */
        public val files: ListProperty<PenpotScreenFile> = objects.listProperty()

        /**
         * If the build fails when a screen breaks a rule, as a spacing without a token or a copy
         * that didn't take the last changes of the library. It is `true` by default, as
         * [Components.strict], and with `false` a box takes the place of the layer.
         */
        public val strict: Property<Boolean> = objects.penpotStrict(providers)

        /** `files("<id>", "<id>")` adds the Penpot files of the screens. */
        public fun files(vararg ids: String) {
            files.addAll(ids.map { PenpotScreenFile(id = it) })
        }

        /**
         * `files("shop") { app -> app.wide("<id>"); app.narrow("<id>") }` adds the Penpot files of
         * the app `shop`.
         */
        public fun files(app: String, action: Action<AppFiles>) {
            action.execute(AppFiles(app = app, add = files::add))
        }

        /** `strict(false)` draws a box in the place of a layer that breaks a rule. */
        public fun strict(value: Boolean = true) {
            strict.set(value)
        }

        /**
         * If a click marked `@missing`, whose screen isn't drawn yet, is only reported, and not a
         * fault. It is `false` by default, and the Gradle property `penpot.allowMissing` sets it
         * for one build, as `-Ppenpot.allowMissing=true`. `penpotGenerate` and `penpotCheck` both
         * read it, and the rest of the faults are still faults.
         */
        public val allowsMissing: Property<Boolean> =
            objects.penpotFlag(providers.gradleProperty(AllowMissingProperty), default = false)

        /** `allowsMissing()` lets the clicks marked `@missing` be only reported. */
        public fun allowsMissing(value: Boolean = true) {
            allowsMissing.set(value)
        }

        public val strings: Strings = objects.newInstance()

        /**
         * The fixed texts of the screens, as their titles, buttons and labels, are strings of the
         * resources of Compose, and no longer parameters: `penpotGenerate` generates them in the
         * default language, the one of the design, and they are translated in the files of the
         * other languages, as `values-es/strings.xml`, which the plugin only reads. The data stays
         * as parameters. The marks `@data` and `@string` say what a text is where the rules can't.
         *
         * It needs the Compose plugin, `org.jetbrains.compose`, which generates the accessors.
         */
        public fun strings(action: Action<Strings> = Action {}) {
            strings.enabled.set(true)
            action.execute(strings)
        }

        public val references: References = objects.newInstance()

        /** The scales at which the samples are drawn as the images of their boards. */
        public fun references(action: Action<References>) {
            action.execute(references)
        }
    }

    /** The Penpot files of the screens of [app]. */
    public class AppFiles
    internal constructor(public val app: String, private val add: (PenpotScreenFile) -> Unit) {

        /** The files with only the `[wide]` boards; one of the other width there is a violation. */
        public fun wide(vararg ids: String) {
            ids.forEach { add(PenpotScreenFile(id = it, app = app, width = "wide")) }
        }

        /** The files with only the `[narrow]` boards, as [wide]. */
        public fun narrow(vararg ids: String) {
            ids.forEach { add(PenpotScreenFile(id = it, app = app, width = "narrow")) }
        }

        /** The files with the boards of both widths. */
        public fun files(vararg ids: String) {
            ids.forEach { add(PenpotScreenFile(id = it, app = app)) }
        }
    }

    /** The strings of the fixed texts of the screens. */
    public abstract class Strings
    @Inject
    constructor(objects: ObjectFactory, layout: ProjectLayout) {

        internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** If the fixed texts are strings, which `strings {}` enables. */
        public val isEnabled: Provider<Boolean>
            get() = enabled

        private val projectDirectory: Directory = layout.projectDirectory

        internal val customDirectory: DirectoryProperty = objects.directoryProperty()

        /**
         * The directory of the resources of Compose of `commonMain`,
         * `src/commonMain/composeResources` by default, as Compose has it.
         */
        public val directory: Provider<Directory> =
            customDirectory.orElse(projectDirectory.dir("src/commonMain/composeResources"))

        /**
         * `directory("common/main/composeResources")` is the directory of the resources of
         * `commonMain`, also for Compose.
         */
        public fun directory(path: String) {
            customDirectory.set(projectDirectory.dir(path))
        }

        /**
         * The name of the files of the strings, `strings.xml` by default. Another one keeps them
         * apart from the ones that the project writes.
         */
        public val fileName: Property<String> = objects.property<String>().convention("strings.xml")

        public fun fileName(name: String) {
            fileName.set(name)
        }

        /** The languages that the strings are translated to, besides the ones with a file. */
        public val languages: ListProperty<String> = objects.listProperty()

        /**
         * `languages("es")` checks that translation although its file, `values-es/strings.xml`,
         * doesn't exist yet.
         */
        public fun languages(vararg names: String) {
            languages.addAll(names.toList())
        }

        /**
         * If the build fails when a translation is missing or unused. It is `false` by default: a
         * warning says it, and the ones that are missing are drawn in the language of the design.
         */
        public val strict: Property<Boolean> = objects.property<Boolean>().convention(false)

        /** `strict()` fails the build when a translation isn't complete. */
        public fun strict(value: Boolean = true) {
            strict.set(value)
        }
    }

    /** The scales of the pictures of the boards of the screens that `penpotTest` compares. */
    public abstract class References @Inject constructor(objects: ObjectFactory) {

        /** The scale of the `[narrow]` boards, 2 by default, the density of a phone. */
        public val narrowScale: Property<Double> = objects.property<Double>().convention(2.0)

        /** The scale of the `[wide]` boards, 1 by default, the density of a desktop. */
        public val wideScale: Property<Double> = objects.property<Double>().convention(1.0)

        internal val scales: Provider<Map<String, Double>> =
            narrowScale.zip(wideScale) { narrow, wide -> mapOf("narrow" to narrow, "wide" to wide) }

        /** `scale(narrow = 3.0, wide = 2.0)` draws the boards at those scales. */
        public fun scale(narrow: Double = 2.0, wide: Double = 1.0) {
            narrowScale.set(narrow)
            wideScale.set(wide)
        }
    }

    public companion object {
        public const val NAME: String = "penpot"

        /** The Gradle property of [version]. */
        public const val VersionProperty: String = "penpot.version"

        /** The Gradle property of [Screens.allowsMissing]. */
        public const val AllowMissingProperty: String = "penpot.allowMissing"

        /** The Gradle property that draws boxes in the place of the faults, for one build. */
        public const val BoxesProperty: String = "penpot.boxes"

        /** The Penpot instance that [server] uses by default. */
        public const val DefaultServer: String = "https://design.penpot.app"
    }
}
