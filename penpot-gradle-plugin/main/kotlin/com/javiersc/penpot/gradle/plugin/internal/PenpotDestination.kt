package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where a click goes, or what it does if it goes nowhere. */
@Serializable
internal sealed interface PenpotDestination : PenpotFact {

    override val part: BlueprintKey
        get() = BlueprintKey.Click

    /** A layer that says where its click goes says it instead of its component. */
    override val subject: Any
        get() = PenpotDestination::class

    /** It goes to the [screen] of any file of the design, or to a [state] of it. */
    @Serializable
    @SerialName("toScreen")
    data class Screen(val screen: String, val state: String? = null) : PenpotDestination {
        override val said: String
            get() = "click: $screen"
    }

    /** It leaves the app to [name], as `Help center`. The screen next to it is the one back. */
    @Serializable
    @SerialName("outside")
    data class Outside(val name: String) : PenpotDestination {
        override val said: String
            get() = "click.outside: $name"
    }

    /** It goes to a screen that isn't drawn yet, with its [name] if somebody has said it. */
    @Serializable
    @SerialName("missing")
    data class Missing(val name: String? = null) : PenpotDestination {
        override val said: String
            get() = listOfNotNull("click.missing", name).joinToString(": ")
    }

    /** The app does something, which the [text] only informs of. */
    @Serializable
    @SerialName("action")
    data class Action(val text: String? = null) : PenpotDestination {
        override val said: String
            get() = listOfNotNull("click.action", text).joinToString(": ")
    }
}
