package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotEnter
import com.javiersc.penpot.gradle.plugin.internal.PenpotGlow
import com.javiersc.penpot.gradle.plugin.internal.PenpotKey
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyAction
import com.javiersc.penpot.gradle.plugin.internal.PenpotLines
import com.javiersc.penpot.gradle.plugin.internal.PenpotPictureHover
import com.javiersc.penpot.gradle.plugin.internal.PenpotSystemBar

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
    Notice("notice"),
    SystemBar("systemBar"),
    Responsive("responsive"),
    AccessibleName("accessibleName"),
    Description("description"),
    Progress("progress"),
    Variants("variants"),
    Shared("shared"),
}

/** The value of a [BlueprintKey] in a layer. */
internal sealed interface BlueprintPart

/** If a text is fixed, and so a string of the app, or data. */
internal sealed interface BlueprintText : BlueprintPart {

    /**
     * It says the string [key], empty until somebody chooses it, with its [pieces] in order. If it
     * [isChosen], it is one of several strings, and the app says which one.
     */
    data class Fixed(
        val key: String,
        val pieces: List<BlueprintPiece> = emptyList(),
        val isChosen: Boolean = false,
    ) : BlueprintText

    /** With [isNumber] the app gives a number, and words without it, also if they are digits. */
    data class Data(val name: String, val isNumber: Boolean = false) : BlueprintText
}

/** Some [words] of a fixed text that the app puts, with [isData], or that look different. */
internal data class BlueprintPiece(
    val name: String,
    val words: String,
    val isData: Boolean = false,
    /** The app gives a number, which chooses the form of a string with a plural. */
    val isNumber: Boolean = false,
    val hasLook: Boolean = false,
    /** How many of the same words are before it, after the piece before. */
    val skips: Int = 0,
)

/**
 * The most [lines] of a text, and what happens when it needs more. One that wraps takes
 * [PenpotLines.All], the ones that it needs. A text that shrinks does it down to the typography
 * token [smallest], or to the smallest one of the design without it.
 */
internal data class BlueprintRoom(
    val lines: Int,
    val tooLong: TooLong,
    val smallest: String? = null,
) : BlueprintPart {

    enum class TooLong(val value: String) {
        Wrap("wrap"),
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

    /** It leaves the app to the place [name], and comes [back] to a screen, or it doesn't. */
    data class Outside(
        val name: String,
        val back: Screen? = null,
        override val role: PenpotClickable? = null,
    ) : BlueprintClick

    /** It goes to a screen that isn't drawn yet, with its [name] if somebody has said it. */
    data class Missing(val name: String? = null, override val role: PenpotClickable? = null) :
        BlueprintClick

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
    /** What opens it from outside, if somebody has said it. */
    val opener: String? = null,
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
        Drawer("drawer"),
        Menu("menu"),
    }
}

/**
 * What a person writes in, with the layer of its [error] and the variants that draw it, whose
 * change takes the milliseconds of the token [duration].
 */
internal data class BlueprintField(
    val type: Type,
    val error: String? = null,
    val focusedVariant: String? = null,
    val errorVariant: String? = null,
    val duration: String? = null,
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
        Choice("choice"),
    }
}

internal data class BlueprintKeyboard(
    val startsHere: Boolean = false,
    val enter: PenpotEnter? = null,
    val arrowsStep: Boolean = false,
    val tabSkips: Boolean = false,
    /** What other keys do. */
    val keys: Map<PenpotKey, PenpotKeyAction> = emptyMap(),
) : BlueprintPart

internal data class BlueprintEffects(
    val spins: Boolean = false,
    val glow: PenpotGlow? = null,
    val appears: Appears? = null,
    /** What its picture does under the pointer. */
    val hover: List<PenpotPictureHover> = emptyList(),
    /** The shadow of a whole component has the color of its picture. */
    val hasShadowOfPicture: Boolean = false,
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

/** A component whose data the app gives once, and every screen shows the same. */
internal data object BlueprintShared : BlueprintPart

/** The component that the screens under construction show in the place of what isn't made. */
internal data object BlueprintNotice : BlueprintPart

/** The [bar] of the system that a screen leaves its space for. */
internal data class BlueprintSystemBar(val bar: PenpotSystemBar) : BlueprintPart

/** The variant that is a smaller drawing, as `size = compact`. */
internal data class BlueprintResponsive(val variant: String) : BlueprintPart

/** What it is for who can't see it. */
internal data class BlueprintAccessibleName(val words: String) : BlueprintPart

/** A free text, which means nothing for the code. */
internal data class BlueprintDescription(val text: String) : BlueprintPart
