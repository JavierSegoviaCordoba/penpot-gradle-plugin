package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotEnter
import com.javiersc.penpot.gradle.plugin.internal.PenpotGlow
import com.javiersc.penpot.gradle.plugin.internal.PenpotKey
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyAction
import com.javiersc.penpot.gradle.plugin.internal.PenpotSystemBar
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The JSON of each part, as Penpot Blueprint writes it. */
internal class BlueprintPartReaderTest {

    private fun read(key: BlueprintKey, json: String): BlueprintPart =
        BlueprintPartReader.read(key, BlueprintValue.parse(json))

    private fun fault(key: BlueprintKey, json: String): String? =
        shouldThrow<BlueprintValueException> { read(key, json) }.message

    @Test
    fun `it reads what a text is and its room 1`() {
        read(
                BlueprintKey.Text,
                """{"kind": "fixed", "key": "seats.left", "pieces": [
                    {"name": "count", "words": "3", "data": true},
                    {"name": "terms", "words": "terms", "color": "color.primary"}]}""",
            )
            .shouldBe(
                BlueprintText.Fixed(
                    key = "seats.left",
                    pieces =
                        listOf(
                            BlueprintPiece("count", "3", isData = true),
                            BlueprintPiece("terms", "terms", hasLook = true),
                        ),
                )
            )
        read(BlueprintKey.Text, """{"kind": "data", "name": "price"}""")
            .shouldBe(BlueprintText.Data("price"))
        read(BlueprintKey.Room, """{"lines": 2, "tooLong": "shrink"}""")
            .shouldBe(BlueprintRoom(2, BlueprintRoom.TooLong.Shrink))
    }

    @Test
    fun `it reads what a thing without words is for who can't see it 1`() {
        read(BlueprintKey.AccessibleName, "\"Previous day\"")
            .shouldBe(BlueprintAccessibleName("Previous day"))
        fault(BlueprintKey.AccessibleName, "\" \"").shouldBe("it is empty")
    }

    @Test
    fun `it reads what a click does and what is clicked 1`() {
        read(
                BlueprintKey.Click,
                """{"kind": "screen", "id": "b-1", "name": "Trips", "file": "f"}""",
            )
            .shouldBe(BlueprintClick.Screen("b-1", "Trips"))
        read(BlueprintKey.Click, """{"kind": "action", "description": "saves", "as": "switch"}""")
            .shouldBe(BlueprintClick.Action("saves", PenpotClickable.Switch))
        read(BlueprintKey.Click, """{"kind": "link", "url": "https://example.com"}""")
            .shouldBe(BlueprintClick.Link("https://example.com"))
        read(BlueprintKey.Click, """{"kind": "undecided", "as": "button"}""")
            .shouldBe(BlueprintClick.Undecided(PenpotClickable.Button))
    }

    @Test
    fun `it reads what a person writes in and its keyboard 1`() {
        read(
                BlueprintKey.Field,
                """{"type": "email", "error": "help", "focusedVariant": "state = focused",
                    "errorVariant": "state = wrong", "selectAll": true}""",
            )
            .shouldBe(
                BlueprintField(
                    type = BlueprintField.Type.Email,
                    error = "help",
                    focusedVariant = "state = focused",
                    errorVariant = "state = wrong",
                    selectsAll = true,
                )
            )
        read(
                BlueprintKey.Keyboard,
                """{"startsHere": true, "enter": "submit", "arrowsStep": true, "tabSkips": true}""",
            )
            .shouldBe(BlueprintKeyboard(true, PenpotEnter.Submit, true, true))
    }

    @Test
    fun `it reads the screens and the other parts 1`() {
        read(
                BlueprintKey.Screen,
                """{"name": "Trips", "size": "both", "opens": "sheet", "title": "My trips",
                    "state": "Empty", "outside": true, "underConstruction": true}""",
            )
            .shouldBe(
                BlueprintScreen(
                    name = "Trips",
                    size = BlueprintScreen.Size.Both,
                    opens = BlueprintScreen.Opens.Sheet,
                    title = "My trips",
                    state = "Empty",
                    isOpenedFromOutside = true,
                    isUnderConstruction = true,
                )
            )
        read(BlueprintKey.List, """{"name": "trips"}""").shouldBe(BlueprintList("trips"))
        read(BlueprintKey.Scroll, "\"horizontal\"").shouldBe(BlueprintScroll.Horizontal)
        read(BlueprintKey.Effects, """{"spins": true, "glow": "color", "appears": "fade"}""")
            .shouldBe(BlueprintEffects(true, PenpotGlow.Color, BlueprintEffects.Appears.Fade))
        read(BlueprintKey.Picture, """{"kind": "fixed"}""").shouldBe(BlueprintPicture(null))
        read(BlueprintKey.Picture, """{"kind": "data", "name": "photo"}""")
            .shouldBe(BlueprintPicture("photo"))
        read(BlueprintKey.Native, """["material", "apple"]""")
            .shouldBe(BlueprintNative(BlueprintNative.System.entries.toSet()))
        read(BlueprintKey.Calendar, """{"view": "months"}""")
            .shouldBe(BlueprintCalendar(PenpotCalendarView.Months))
        read(BlueprintKey.Custom, """{"name": "route map"}""")
            .shouldBe(BlueprintCustom("route map"))
        read(BlueprintKey.Navigation, "true").shouldBe(BlueprintNavigation)
        read(BlueprintKey.SystemBar, "\"pinned\"")
            .shouldBe(BlueprintSystemBar(PenpotSystemBar.Pinned))
        read(BlueprintKey.Responsive, """{"variant": "size = compact"}""")
            .shouldBe(BlueprintResponsive("size = compact"))
        read(BlueprintKey.Description, "\"The main button\"")
            .shouldBe(BlueprintDescription("The main button"))
    }

    @Test
    fun `it reads a click that leaves the app, or goes to what isn't drawn 1`() {
        read(
                BlueprintKey.Click,
                """{"kind": "outside", "name": "Help center", "as": "tab",
                    "back": {"id": "b-1", "name": "Trips", "file": "f"}}""",
            )
            .shouldBe(
                BlueprintClick.Outside(
                    name = "Help center",
                    back = BlueprintClick.Screen("b-1", "Trips"),
                    role = PenpotClickable.Tab,
                )
            )
        read(BlueprintKey.Click, """{"kind": "outside", "name": "Terms"}""")
            .shouldBe(BlueprintClick.Outside("Terms"))
        // The window writes it before somebody says where to
        read(BlueprintKey.Click, """{"kind": "outside", "name": ""}""")
            .shouldBe(BlueprintClick.Undecided())
        read(BlueprintKey.Click, """{"kind": "missing", "name": "Refunds"}""")
            .shouldBe(BlueprintClick.Missing("Refunds"))
        read(BlueprintKey.Click, """{"kind": "missing"}""").shouldBe(BlueprintClick.Missing())
    }

    @Test
    fun `it reads the texts, the fields, the keys and the screens with all that they can say 1`() {
        read(BlueprintKey.Text, """{"kind": "fixed", "key": "status.paid", "chosen": true}""")
            .shouldBe(BlueprintText.Fixed("status.paid", isChosen = true))
        read(
                BlueprintKey.Room,
                """{"lines": 1, "tooLong": "shrink", "smallest": "type.small"}""",
            )
            .shouldBe(BlueprintRoom(1, BlueprintRoom.TooLong.Shrink, "type.small"))
        read(
                BlueprintKey.Field,
                """{"type": "text", "focusedVariant": "state = typing",
                    "duration": "motion.fast"}""",
            )
            .shouldBe(
                BlueprintField(
                    BlueprintField.Type.Text,
                    focusedVariant = "state = typing",
                    duration = "motion.fast",
                )
            )
        read(
                BlueprintKey.Keyboard,
                """{"keys": {"arrowRight": "increment", "shiftTab": "previous",
                    "escape": "dismiss"}}""",
            )
            .shouldBe(
                BlueprintKeyboard(
                    keys =
                        mapOf(
                            PenpotKey.ArrowRight to PenpotKeyAction.Increment,
                            PenpotKey.ShiftTab to PenpotKeyAction.Previous,
                            PenpotKey.Escape to PenpotKeyAction.Dismiss,
                        )
                )
            )
        read(BlueprintKey.Effects, """{"glow": "shadow"}""")
            .shouldBe(BlueprintEffects(hasShadowOfPicture = true))
        read(BlueprintKey.Notice, "\"underConstruction\"").shouldBe(BlueprintNotice)
        read(
                BlueprintKey.Screen,
                """{"name": "Menu", "size": "narrow", "opens": "drawer",
                    "outside": "A notification"}""",
            )
            .shouldBe(
                BlueprintScreen(
                    name = "Menu",
                    size = BlueprintScreen.Size.Narrow,
                    opens = BlueprintScreen.Opens.Drawer,
                    isOpenedFromOutside = true,
                    opener = "A notification",
                )
            )
    }

    @Test
    fun `it reads what a progress, the variants and the numbers are 1`() {
        read(BlueprintKey.Progress, "\"width\"").shouldBe(BlueprintProgress.Width)
        read(BlueprintKey.Progress, "\"height\"").shouldBe(BlueprintProgress.Height)
        read(
                BlueprintKey.Variants,
                """{"selected": "checked = yes", "disabled": "state = off",
                    "chosenByApp": ["tone", "size"]}""",
            )
            .shouldBe(
                BlueprintVariantMeaning("checked = yes", "state = off", setOf("tone", "size"))
            )
        read(BlueprintKey.Text, """{"kind": "data", "name": "count", "number": true}""")
            .shouldBe(BlueprintText.Data("count", isNumber = true))
        fault(BlueprintKey.Progress, "\"depth\"")
            .shouldBe("it is `depth`, and it has to be `width` or `height`")
        fault(
                BlueprintKey.Text,
                """{"kind": "fixed", "key": "", "pieces": [
                    {"name": "count", "words": "3", "number": true}]}""",
            )
            .shouldBe("`pieces.0.number` is of a piece without `data`: only data is a number")
    }

    @Test
    fun `it says why a value can't be read 1`() {
        fault(BlueprintKey.Keyboard, """{"keys": {"space": "next"}}""")
            .shouldBe(
                "`keys` has `space`, and it can only have `arrowUp` or `arrowDown` or " +
                    "`arrowLeft` or `arrowRight` or `enter` or `escape` or `tab` or `shiftTab`"
            )
        fault(BlueprintKey.Keyboard, """{"keys": {"tab": "jump"}}""")
            .shouldBe(
                "`keys.tab` is `jump`, and it has to be `increment` or `decrement` or `next` or " +
                    "`previous` or `submit` or `dismiss`"
            )
        fault(
                BlueprintKey.Screen,
                """{"name": "Trips", "size": "wide", "opens": "page",
            "outside": false}""",
            )
            .shouldBe("`outside` is false, and it can only be true: without it, it is false")
        fault(BlueprintKey.Room, """{"lines": 0, "tooLong": "ellipsis"}""")
            .shouldBe("`lines` is 0, and it has to be a whole number from 1")
        fault(BlueprintKey.Room, """{"lines": 1, "tooLong": "cut"}""")
            .shouldBe(
                "`tooLong` is `cut`, and it has to be `wrap` or `ellipsis` or `shrink` or `icon`"
            )
        fault(BlueprintKey.Room, """{"lines": 1}""").shouldBe("it has no `tooLong`")
        fault(BlueprintKey.Room, """{"lines": 1, "tooLong": "wrap"}""")
            .shouldBe("it has `lines`, which this version of the plugin doesn't know")
        fault(BlueprintKey.Text, """{"kind": "data", "name": "price", "key": "a"}""")
            .shouldBe("it has `key`, which this version of the plugin doesn't know")
        fault(
                BlueprintKey.Text,
                """{"kind": "fixed", "key": "", "pieces": [{"name": "1st", "words": "3"}]}""",
            )
            .shouldBe(
                "`pieces.0.name` is `1st`, and it has to be a name for the code, as `pickup_point`"
            )
        fault(BlueprintKey.Navigation, "false")
            .shouldBe("it is false, and it can only be true: without it, it is false")
        fault(BlueprintKey.Native, "[]").shouldBe("it has no system: write one, or remove it")
        fault(BlueprintKey.List, "\"trips\"")
            .shouldBe("it is \"trips\", and it has to be an object")
        fault(BlueprintKey.Description, "{").shouldBe("it isn't JSON: `{`")
    }
}
