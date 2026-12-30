package com.javiersc.penpot.gradle.plugin.tasks

import com.javiersc.penpot.gradle.plugin.PenpotDarkTheme
import com.javiersc.penpot.gradle.plugin.PenpotScreenFile
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesign
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFiles
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignFolder
import com.javiersc.penpot.gradle.plugin.internal.PenpotDesignSource
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGroups
import com.javiersc.penpot.gradle.plugin.internal.PenpotFonts
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedCode
import com.javiersc.penpot.gradle.plugin.internal.PenpotGenerationException
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotMaterial3Config
import com.javiersc.penpot.gradle.plugin.internal.PenpotMaterial3Dark
import com.javiersc.penpot.gradle.plugin.internal.PenpotResources
import com.javiersc.penpot.gradle.plugin.internal.PenpotThemeSelection
import com.javiersc.penpot.gradle.plugin.internal.customMarks
import com.javiersc.penpot.gradle.plugin.internal.penpotFail
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity

/**
 * A task that reads the design that `penpotDownload` leaves with the rules of the build: which
 * files, components and screens it has, their marks and their themes.
 */
public interface PenpotDesignTask : Task {

    /** The design, as `penpotDownload` leaves it. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val designDirectory: DirectoryProperty

    /** The id of the Penpot file with the tokens and the components. */
    @get:Input public val fileId: Property<String>

    /** If it has the components, and not only the theme. */
    @get:Input public val hasComponents: Property<Boolean>

    /** The Penpot files with the screens, empty without them. */
    @get:Input public val screenFiles: ListProperty<PenpotScreenFile>

    /** The Penpot group of the icons, `Icons` by default. */
    @get:Input public val iconsGroup: Property<String>

    /** The Penpot group of the images, `Images` by default. */
    @get:Input public val imagesGroup: Property<String>

    @get:Input public val packageName: Property<String>

    @get:Input public val themeName: Property<String>

    /** The Penpot names or groups of the components to generate; all of them if it is empty. */
    @get:Input public val includes: ListProperty<String>

    /** The Penpot names or groups of the components not to generate nor report. */
    @get:Input public val excludes: ListProperty<String>

    /** The marks that the project declares, as `heatmap` for `@heatmap`. */
    @get:Input public val customMarks: ListProperty<String>

    /** If the components are stories of Storybook: its plugin is applied and it isn't off. */
    @get:Input public val storybook: Property<Boolean>

    /** If the theme provides the one of Material 3, with the slots of the next maps. */
    @get:Input public val material3: Property<Boolean>

    @get:Input public val material3Colors: MapProperty<String, String>

    @get:Input public val material3Typography: MapProperty<String, String>

    @get:Input public val material3Shapes: MapProperty<String, String>

    /** The dark themes, for the slots that the design doesn't have. */
    @get:Input public val material3DarkThemes: SetProperty<PenpotDarkTheme>

    /** If the project says that no theme is dark. */
    @get:Input public val material3IsWithoutDark: Property<Boolean>

    /**
     * The Penpot theme group of the theme where the components with the mark `@material` are the
     * official ones, as `Style`; without it, no theme has them.
     */
    @get:Input @get:Optional public val material3ThemeGroup: Property<String>

    /** The theme where the components are the official ones, as `Material`. */
    @get:Input @get:Optional public val material3Theme: Property<String>

    /** The fonts of the project, whose heights say where the letters of the texts rest. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public val fontFiles: ConfigurableFileCollection
}

/** Where the tasks find the design. */
internal val PenpotDesignTask.designFolder: PenpotDesignFolder
    get() = PenpotDesignFolder(designDirectory.get().asFile)

/** The design that is downloaded, or null if there is none, as in a sync without a connection. */
internal fun PenpotDesignTask.source(): PenpotDesignSource? =
    PenpotDesignSource.read(
        folder = designFolder,
        files =
            PenpotDesignFiles(
                library = fileId.get(),
                hasComponents = hasComponents.get(),
                screens = screenFiles.get(),
                drawings = PenpotDrawingGroups(iconsGroup.get(), imagesGroup.get()),
            ),
        customMarks = PenpotMarks.customMarks(customMarks.get()),
    )

internal fun PenpotDesignTask.themeSelection(): PenpotThemeSelection? {
    val group: String = material3ThemeGroup.orNull ?: return null
    val theme: String = material3Theme.orNull ?: return null
    return PenpotThemeSelection(group = group, theme = theme)
}

internal fun PenpotDesignTask.config(): PenpotComponentsConfig =
    PenpotComponentsConfig(
        packageName = packageName.get(),
        themeName = themeName.get(),
        fonts = PenpotFonts.of(fontFiles),
        includes = includes.get(),
        excludes = excludes.get(),
        iconsGroup = iconsGroup.get(),
        imagesGroup = imagesGroup.get(),
        material3Theme = themeSelection(),
        storybook = storybook.get(),
    )

/**
 * The design of the [tokens], the [components] and the [screens], null without screens, with its
 * images in [resources] if it isn't null, and with the calls of the inspector if it [isInspected].
 */
internal fun PenpotDesignTask.design(
    tokens: String,
    components: String,
    screens: String?,
    resources: PenpotResources? = null,
    isInspected: Boolean = false,
): PenpotDesign =
    PenpotDesign(
        tokens = tokens,
        components = components,
        screens = screens,
        config = config().copy(resources = resources, inspector = isInspected),
        customMarks = PenpotMarks.customMarks(customMarks.get()),
    )

private fun PenpotDesignTask.material3Dark(): PenpotMaterial3Dark {
    val themes: List<PenpotThemeSelection> =
        material3DarkThemes.get().map { PenpotThemeSelection(group = it.group, theme = it.theme) }
    val isWithout: Boolean = material3IsWithoutDark.get()
    return when {
        isWithout && themes.isNotEmpty() ->
            penpotFail("`material3 { }` has both `dark()` and `withoutDark()`: leave only one")
        isWithout -> PenpotMaterial3Dark.None
        themes.isEmpty() -> PenpotMaterial3Dark.Unsaid
        else -> PenpotMaterial3Dark.Themes(themes)
    }
}

/** The theme of [source], whose token values have the visibility [tokenVisibility]. */
internal fun PenpotDesignTask.theme(
    source: PenpotDesignSource,
    tokenVisibility: String,
): PenpotGeneratedCode =
    PenpotDesign.theme(
        tokens = source.tokens,
        components = source.components,
        config = config(),
        customMarks = PenpotMarks.customMarks(customMarks.get()),
        tokenVisibility = tokenVisibility,
        material3 =
            PenpotMaterial3Config(
                    colors = material3Colors.get(),
                    typography = material3Typography.get(),
                    shapes = material3Shapes.get(),
                    dark = material3Dark(),
                )
                .takeIf { material3.get() },
    )

/** Runs [action], whose faults of the design fail the task with their message alone. */
internal fun <T> failing(action: () -> T): T =
    try {
        action()
    } catch (exception: PenpotGenerationException) {
        throw GradleException(exception.message.orEmpty(), exception)
    }
