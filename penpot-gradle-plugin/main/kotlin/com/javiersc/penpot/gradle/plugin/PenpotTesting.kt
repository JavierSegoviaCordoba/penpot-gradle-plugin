package com.javiersc.penpot.gradle.plugin

import javax.inject.Inject
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.listProperty
import org.gradle.kotlin.dsl.property

/** The screenshot tests of the design: which ones there are, and how they compare. */
public abstract class PenpotTesting @Inject constructor(objects: ObjectFactory) {

    internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

    /** If there are screenshot tests, which `testing {}` enables. */
    public val isEnabled: Provider<Boolean>
        get() = enabled

    internal val hasComponents: Property<Boolean> = objects.property<Boolean>().convention(false)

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

    /**
     * The files of [theme] and of what it uses of the project. A project without `wasmJs` needs
     * them, as its tests compile nothing else of it; in the others, they are ignored.
     */
    public val themeFiles: ConfigurableFileCollection = objects.fileCollection()

    /**
     * Draws in the composable [name], which is in [files], as `theme("com.example.TestTheme",
     * "src/commonMain/kotlin/TestTheme.kt")`. Only a project without `wasmJs` needs the [files].
     */
    public fun theme(name: String, vararg files: Any) {
        theme.set(name)
        themeFiles.from(*files)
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
     * The color token of the background that [theme] paints, as `color.background`, which is around
     * the components in their pictures; white without it.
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
