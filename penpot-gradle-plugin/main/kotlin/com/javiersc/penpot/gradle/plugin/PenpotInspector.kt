package com.javiersc.penpot.gradle.plugin

import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.InvalidUserDataException
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.kotlin.dsl.property

/** The inspector of the design in the app, while it is developed. */
public interface PenpotInspection {

    public val inspector: PenpotInspector

    /**
     * Also generates `PenpotInspector { App() }`, which draws the app with a floating button over
     * it: it says the screen, and the component that is clicked, with their links to Penpot and
     * Storybook, and starts an issue of GitHub about them.
     *
     * It is only there in a build that asks for it, `-Ppenpot.inspector=true`. In any other one
     * `PenpotInspector` only draws its content, and nothing of the inspector is in the code.
     */
    public fun inspector(action: Action<PenpotInspector> = Action {}) {
        inspector.enabled.set(true)
        action.execute(inspector)
    }
}

/** What the inspector of the design links to. */
public abstract class PenpotInspector
@Inject
constructor(objects: ObjectFactory, providers: ProviderFactory) {

    internal val enabled: Property<Boolean> = objects.property<Boolean>().convention(false)

    /** If `PenpotInspector` is generated, which `inspector {}` enables. */
    public val isEnabled: Provider<Boolean>
        get() = enabled

    /**
     * If this build has the inspector, and not only the call that draws the app. The Gradle
     * property `penpot.inspector` says it, which is `false` without it.
     */
    public val isActive: Property<Boolean> =
        objects
            .property<Boolean>()
            .convention(
                providers.gradleProperty(ActiveProperty).map(String::toBoolean).orElse(false)
            )

    /** The address of Storybook; without it, or without its plugin, there are no links to it. */
    public val storybook: Property<String> = objects.property()

    /** `storybook("http://localhost:6006")` links each component to its story there. */
    public fun storybook(url: String) {
        storybook.set(url)
    }

    /** The repository of GitHub of the issues, as `john-doe/shop`; without it there are none. */
    public val repository: Property<String> = objects.property()

    /** The template of the issues, the name of its file in the repository, as `design.md`. */
    public val template: Property<String> = objects.property()

    /** `issues("john-doe/shop", template = "design.md")` starts the issues in that repository. */
    public fun issues(repository: String, template: String? = null) {
        if (!Repository.matches(repository)) {
            throw InvalidUserDataException(
                "`$repository` isn't a repository of GitHub: write its owner and its name in " +
                    "`penpot { inspector { issues(\"john-doe/shop\") } }`"
            )
        }
        this.repository.set(repository)
        this.template.set(template)
    }

    public companion object {
        /** The Gradle property of [isActive]. */
        public const val ActiveProperty: String = "penpot.inspector"

        private val Repository: Regex = Regex("""[\w.-]+/[\w.-]+""")
    }
}
