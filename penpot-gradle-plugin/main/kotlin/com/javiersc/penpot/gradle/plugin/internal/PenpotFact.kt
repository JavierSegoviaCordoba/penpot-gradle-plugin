package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Something that Penpot Blueprint says of a component, of a layer or of the board of a screen. */
@Serializable
internal sealed interface PenpotFact {

    /** What it is called in Penpot Blueprint, where a person says it, for the messages. */
    val said: String

    /** The part of Blueprint that says it. */
    val part: BlueprintKey

    /** What it is about. A layer has one fact about each thing: the closest one that is said. */
    val subject: Any
        get() = this::class

    /** Its code is written by hand, so it isn't generated. */
    @Serializable
    @SerialName("custom")
    data class Custom(val name: String) : PenpotFact {
        override val said: String
            get() = "custom: $name"

        override val part: BlueprintKey
            get() = BlueprintKey.Custom
    }

    /** It is clicked whole, as a [role]. */
    @Serializable
    @SerialName("click")
    data class Click(val role: PenpotClickable = PenpotClickable.Button) : PenpotFact {
        override val said: String
            get() = role.value?.let { "click.as: $it" } ?: "click"

        override val part: BlueprintKey
            get() = BlueprintKey.Click
    }

    /** This copy of a clicked component isn't clicked. */
    @Serializable
    @SerialName("notClicked")
    data object NotClicked : PenpotFact {
        override val said: String
            get() = "click: null"

        override val part: BlueprintKey
            get() = BlueprintKey.Click
    }

    /** The copy [layer] of a component isn't clicked, although its own component is. */
    @Serializable
    @SerialName("layerNotClicked")
    data class LayerNotClicked(val layer: String) : PenpotFact {
        override val said: String
            get() = "click: null` in `$layer"

        override val part: BlueprintKey
            get() = BlueprintKey.Click

        override val subject: Any
            get() = this
    }

    /** A person writes in it. */
    @Serializable
    @SerialName("field")
    data class Field(val field: PenpotTextField) : PenpotFact {
        override val said: String
            get() = "field.type: ${this.field.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Field
    }

    /**
     * Its [variant] is what a field draws while it has the focus. The change takes the milliseconds
     * of the number token [duration].
     */
    @Serializable
    @SerialName("focused")
    data class Focused(val variant: PenpotStateVariant, val duration: String? = null) : PenpotFact {
        override val said: String
            get() = "field.focusedVariant: ${variant.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Field
    }

    /** Its [variant] is what a field draws with an error, whose message is in the text [text]. */
    @Serializable
    @SerialName("error")
    data class Error(val text: String, val variant: PenpotStateVariant) : PenpotFact {
        override val said: String
            get() = "field.error: $text"

        override val part: BlueprintKey
            get() = BlueprintKey.Field
    }

    /** A field selects all of its text when it gets the focus. */
    @Serializable
    @SerialName("selectsAll")
    data object SelectsAll : PenpotFact {
        override val said: String
            get() = "field.selectAll"

        override val part: BlueprintKey
            get() = BlueprintKey.Field
    }

    /** What Enter does in a field, or that Enter clicks this button. */
    @Serializable
    @SerialName("enter")
    data class Enter(val enter: PenpotEnter) : PenpotFact {
        override val said: String
            get() = "keyboard.enter: ${enter.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Keyboard
    }

    /** It has the focus when its screen opens. */
    @Serializable
    @SerialName("startsFocus")
    data object StartsFocus : PenpotFact {
        override val said: String
            get() = "keyboard.startsHere"

        override val part: BlueprintKey
            get() = BlueprintKey.Keyboard
    }

    /** The focus of the keyboard skips the [layer]. */
    @Serializable
    @SerialName("focusSkips")
    data class FocusSkips(val layer: String) : PenpotFact {
        override val said: String
            get() = "keyboard.tabSkips` in `$layer"

        override val part: BlueprintKey
            get() = BlueprintKey.Keyboard

        override val subject: Any
            get() = this
    }

    /** What a key does while a field has the focus. */
    @Serializable
    @SerialName("key")
    data class Key(val binding: PenpotKeyBinding) : PenpotFact {
        override val said: String
            get() = "keyboard.keys: ${binding.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Keyboard

        override val subject: Any
            get() = Key::class to binding.key
    }

    /** It is a component of Material in the theme of Material 3. */
    @Serializable
    @SerialName("official")
    data class Official(val component: PenpotMaterial3Component) : PenpotFact {
        override val said: String
            get() = "native: material"

        override val part: BlueprintKey
            get() = BlueprintKey.Native
    }

    /** The drop shadows of its root have the main color of its picture. */
    @Serializable
    @SerialName("shadowOfPicture")
    data object ShadowOfPicture : PenpotFact {
        override val said: String
            get() = "effects.glow: shadow"

        override val part: BlueprintKey
            get() = BlueprintKey.Effects
    }

    /** The drop shadows of a picture have its colors. */
    @Serializable
    @SerialName("glow")
    data class Glow(val glow: PenpotGlow) : PenpotFact {
        override val said: String
            get() = "effects.glow: ${glow.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Effects
    }

    /** What its picture does under the pointer. */
    @Serializable
    @SerialName("hover")
    data class Hover(val hover: List<PenpotPictureHover>) : PenpotFact {
        override val said: String
            get() = "effects.hover: ${hover.joinToString { it.value }}"

        override val part: BlueprintKey
            get() = BlueprintKey.Effects
    }

    /** It turns forever, as the ring of something that is loading. */
    @Serializable
    @SerialName("spins")
    data object Spins : PenpotFact {
        override val said: String
            get() = "effects.spins"

        override val part: BlueprintKey
            get() = BlueprintKey.Effects
    }

    /** A row of one line that scrolls the layers that don't fit in its width. */
    @Serializable
    @SerialName("scrolls")
    data object Scrolls : PenpotFact {
        override val said: String
            get() = "scroll: horizontal"

        override val part: BlueprintKey
            get() = BlueprintKey.Scroll
    }

    /** Its days are the ones of a calendar, which takes real dates. */
    @Serializable
    @SerialName("calendar")
    data class Calendar(val view: PenpotCalendarView) : PenpotFact {
        override val said: String
            get() = "calendar.view: ${view.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Calendar
    }

    /** Its [variant] is only a smaller drawing, which its composable scales itself. */
    @Serializable
    @SerialName("scaled")
    data class Scaled(val variant: PenpotStateVariant) : PenpotFact {
        override val said: String
            get() = "responsive.variant: ${variant.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.Responsive
    }

    /**
     * The most lines of a text, [PenpotLines.All] for the ones that it needs. A copy says it of the
     * text [layer] of its component.
     */
    @Serializable
    @SerialName("lines")
    data class Lines(val count: Int, val layer: String? = null) : PenpotFact {
        override val said: String
            get() {
                val lines: String = if (count == PenpotLines.All) "all" else "$count"
                return "room.lines: ${if (layer == null) lines else "$layer = $lines"}"
            }

        override val part: BlueprintKey
            get() = BlueprintKey.Room

        override val subject: Any
            get() = Lines::class to layer
    }

    /** A text gets smaller to fit, down to the size of the typography token [smallest]. */
    @Serializable
    @SerialName("shrinks")
    data class Shrinks(val smallest: String) : PenpotFact {
        override val said: String
            get() = "room.smallest: $smallest"

        override val part: BlueprintKey
            get() = BlueprintKey.Room
    }

    /** It hides the text [layer] where its row has no room for it, and its icon is left. */
    @Serializable
    @SerialName("collapses")
    data class Collapses(val layer: String) : PenpotFact {
        override val said: String
            get() = "room.tooLong: icon` in `$layer"

        override val part: BlueprintKey
            get() = BlueprintKey.Room
    }

    /** What a text is: a string of the design, data of the app, or a string that it chooses. */
    @Serializable
    @SerialName("text")
    data class Text(val choice: PenpotTextChoice) : PenpotFact {
        override val said: String
            get() = choice.said

        override val part: BlueprintKey
            get() = BlueprintKey.Text
    }

    /** It is a menu or a bar, which a screen under construction still draws. */
    @Serializable
    @SerialName("navigation")
    data object Navigation : PenpotFact {
        override val said: String
            get() = "navigation"

        override val part: BlueprintKey
            get() = BlueprintKey.Navigation
    }

    /** It is what the screens under construction show in the place of what isn't made. */
    @Serializable
    @SerialName("notice")
    data object Notice : PenpotFact {
        override val said: String
            get() = "notice"

        override val part: BlueprintKey
            get() = BlueprintKey.Notice
    }

    /** What a screen leaves free for a [bar] of the system. */
    @Serializable
    @SerialName("systemBar")
    data class SystemBar(val bar: PenpotSystemBar) : PenpotFact {
        override val said: String
            get() = "systemBar: ${bar.value}"

        override val part: BlueprintKey
            get() = BlueprintKey.SystemBar
    }

    /** It is the part of its track that fills, along its width if it [isHorizontal]. */
    @Serializable
    @SerialName("progress")
    data class Progress(val isHorizontal: Boolean) : PenpotFact {
        override val said: String
            get() = "progress: ${if (isHorizontal) "width" else "height"}"

        override val part: BlueprintKey
            get() = BlueprintKey.Progress
    }

    /**
     * Which variant of a component is [selected] and which one is [disabled], and the properties
     * that are [chosenByApp] in the copies.
     */
    @Serializable
    @SerialName("variants")
    data class Variants(
        val selected: PenpotStateVariant? = null,
        val disabled: PenpotStateVariant? = null,
        val chosenByApp: Set<String> = emptySet(),
    ) : PenpotFact {
        override val said: String
            get() = "variants"

        override val part: BlueprintKey
            get() = BlueprintKey.Variants
    }

    /** What it is for who can't see it, as `Previous day` for an arrow. */
    @Serializable
    @SerialName("accessibleName")
    data class AccessibleName(val words: String) : PenpotFact {
        override val said: String
            get() = "accessibleName: $words"

        override val part: BlueprintKey
            get() = BlueprintKey.AccessibleName
    }
}
