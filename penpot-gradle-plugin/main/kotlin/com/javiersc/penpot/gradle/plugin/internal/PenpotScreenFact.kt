package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the board of a screen is, besides its name and its width. */
@Serializable
internal sealed interface PenpotScreenFact : PenpotFact {

    override val part: BlueprintKey
        get() = BlueprintKey.Screen

    /** It isn't finished, so only its navigation and the notice are generated. */
    @Serializable
    @SerialName("underConstruction")
    data object UnderConstruction : PenpotScreenFact {
        override val said: String
            get() = "screen.underConstruction"
    }

    /** What the button of the notice that goes to this screen says, instead of its name. */
    @Serializable
    @SerialName("title")
    data class Title(val text: String) : PenpotScreenFact {
        override val said: String
            get() = "screen.title: $text"
    }

    /** Something from outside the app opens it, the [opener] if somebody has said it. */
    @Serializable
    @SerialName("openedFromOutside")
    data class OpenedFromOutside(val opener: String? = null) : PenpotScreenFact {
        override val said: String
            get() = listOfNotNull("screen.outside", opener).joinToString(": ")
    }

    /** It is the state [name] of another [screen]. */
    @Serializable
    @SerialName("state")
    data class State(val screen: String, val name: String) : PenpotScreenFact {
        override val said: String
            get() = "screen.state: $name"
    }
}
