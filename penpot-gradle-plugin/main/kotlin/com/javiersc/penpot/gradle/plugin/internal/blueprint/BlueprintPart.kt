package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotEnter
import com.javiersc.penpot.gradle.plugin.internal.PenpotGlow

/** Each thing that Penpot Blueprint says of a layer, by the [key] that has it in the layer. */
internal enum class BlueprintKey(val key: String) {
    Text("text"),
    Room("room"),
    Click("click"),
    List("list"),
    Scroll("scroll"),
    Screen("screen"),
    Field("field"),
    Keyboard("keyboard"),
    Effects("effects"),
    Picture("picture"),
    Native("native"),
    Calendar("calendar"),
    Custom("custom"),
    Navigation("navigation"),
    SystemBar("systemBar"),
    Responsive("responsive"),
    Description("description"),
}

/** The value of a [BlueprintKey] in a layer. */
internal sealed interface BlueprintPart

/** If a text is fixed, and so a string of the app, or data. */
internal sealed interface BlueprintText : BlueprintPart {

    /** It says the string [key], empty until somebody chooses it, with its [pieces] in order. */
    data class Fixed(val key: String, val pieces: List<BlueprintPiece> = emptyList()) :
        BlueprintText

    data class Data(val name: String) : BlueprintText
}

/** Some [words] of a fixed text that the app puts, with [isData], or that look different. */
internal data class BlueprintPiece(
    val name: String,
    val words: String,
    val isData: Boolean = false,
    val hasLook: Boolean = false,
)

/** The most [lines] of a text, and what happens when it needs more. */
internal data class BlueprintRoom(val lines: Int, val tooLong: TooLong) : BlueprintPart {

    enum class TooLong(val value: String) {
        Ellipsis("ellipsis"),
        Shrink("shrink"),
        Icon("icon"),
    }
}

/** What a click does. Without a [role] it is a button, or what its component is. */
internal sealed interface BlueprintClick : BlueprintPart {

    val role: PenpotClickable?

    val roleOrButton: PenpotClickable
        get() = role ?: PenpotClickable.Button

    /** It goes to the board [id], the screen [name], of any file. */
    data class Screen(
        val id: String,
        val name: String,
        override val role: PenpotClickable? = null,
    ) : BlueprintClick

    data class Action(
        val description: String,
        override val role: PenpotClickable? = null,
    ) : BlueprintClick

    data class Link(val url: String, override val role: PenpotClickable? = null) : BlueprintClick

    /** Nobody has said it yet. */
    data class Undecided(override val role: PenpotClickable? = null) : BlueprintClick
}

internal data class BlueprintList(val name: String) : BlueprintPart

internal enum class BlueprintScroll(val value: String) : BlueprintPart {
    Vertical("vertical"),
    Horizontal("horizontal"),
}

/** The screen, or the [state] of one, that a board draws. */
internal data class BlueprintScreen(
    val name: String,
    val size: Size,
    val opens: Opens,
    val title: String? = null,
    val state: String? = null,
    val isOpenedFromOutside: Boolean = false,
    val isUnderConstruction: Boolean = false,
) : BlueprintPart {

    enum class Size(val value: String) {
        Narrow("narrow"),
        Wide("wide"),
        Both("both"),
    }

    enum class Opens(val value: String) {
        Page("page"),
        Dialog("dialog"),
        Sheet("sheet"),
        Panel("panel"),
        Menu("menu"),
    }
}

/** What a person writes in, with the layer of its [error] and the variants that draw it. */
internal data class BlueprintField(
    val type: Type,
    val error: String? = null,
    val focusedVariant: String? = null,
    val errorVariant: String? = null,
    val selectsAll: Boolean = false,
) : BlueprintPart {

    enum class Type(val value: String) {
        Text("text"),
        Lines("lines"),
        Email("email"),
        Password("password"),
        Number("number"),
        Amount("amount"),
        Phone("phone"),
        Date("date"),
        Search("search"),
        Code("code"),
    }
}

internal data class BlueprintKeyboard(
    val startsHere: Boolean = false,
    val enter: PenpotEnter? = null,
    val arrowsStep: Boolean = false,
    val tabSkips: Boolean = false,
) : BlueprintPart

internal data class BlueprintEffects(
    val spins: Boolean = false,
    val glow: PenpotGlow? = null,
    val appears: Appears? = null,
) : BlueprintPart {

    enum class Appears(val value: String) {
        Fade("fade"),
        Slide("slide"),
        Grow("grow"),
    }
}

/** A picture of the design, or the one that the app puts, by its name in [data]. */
internal data class BlueprintPicture(val data: String?) : BlueprintPart

/** The systems whose own component takes the place of the drawing. */
internal data class BlueprintNative(val systems: Set<System>) : BlueprintPart {

    enum class System(val value: String) {
        Material("material"),
        Apple("apple"),
    }
}

internal data class BlueprintCalendar(val view: PenpotCalendarView) : BlueprintPart

/** What the app draws by hand. */
internal data class BlueprintCustom(val name: String) : BlueprintPart

internal data object BlueprintNavigation : BlueprintPart

internal enum class BlueprintSystemBar(val value: String) : BlueprintPart {
    Status("status"),
    Navigation("navigation"),
    Pinned("pinned"),
}

/** The variant that is a smaller drawing, as `size = compact`. */
internal data class BlueprintResponsive(val variant: String) : BlueprintPart

/** A free text, which means nothing for the code. */
internal data class BlueprintDescription(val text: String) : BlueprintPart
