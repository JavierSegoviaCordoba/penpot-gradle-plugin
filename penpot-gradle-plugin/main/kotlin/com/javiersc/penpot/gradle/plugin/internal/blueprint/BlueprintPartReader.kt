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

/**
 * Reads each part of a layer with the format of Penpot Blueprint:
 * https://github.com/JavierSegoviaCordoba/penpot-blueprint/blob/main/docs/format.md
 */
internal object BlueprintPartReader {

    /** The name of a piece of a text, as `count` or `pickup_point`. */
    private val Name: Regex = Regex("[a-zA-Z][a-zA-Z0-9_]*")

    /** The glow of a component whose whole shadow has the color of its picture. */
    private const val ShadowGlow: String = "shadow"

    fun read(key: BlueprintKey, value: BlueprintValue): BlueprintPart =
        when (key) {
            BlueprintKey.Text -> text(value)
            BlueprintKey.Room -> room(value)
            BlueprintKey.Click -> click(value)
            BlueprintKey.List -> value.fields().run { only(BlueprintList(get("name").string())) }
            BlueprintKey.Scroll -> value.option(BlueprintScroll.entries) { it.value }
            BlueprintKey.Screen -> screen(value)
            BlueprintKey.Field -> field(value)
            BlueprintKey.Keyboard -> keyboard(value)
            BlueprintKey.Effects -> effects(value)
            BlueprintKey.Picture -> picture(value)
            BlueprintKey.Native -> native(value)
            BlueprintKey.Calendar ->
                value.fields().run {
                    val view = get("view").option(PenpotCalendarView.entries) { it.value }
                    only(BlueprintCalendar(view))
                }
            BlueprintKey.Custom ->
                value.fields().run { only(BlueprintCustom(get("name").string())) }
            BlueprintKey.Navigation -> {
                value.yes()
                BlueprintNavigation
            }
            BlueprintKey.Shared -> {
                value.yes()
                BlueprintShared
            }
            BlueprintKey.Notice -> {
                value.option(listOf("underConstruction")) { it }
                BlueprintNotice
            }
            BlueprintKey.SystemBar ->
                BlueprintSystemBar(value.option(PenpotSystemBar.entries) { it.value })
            BlueprintKey.Responsive ->
                value.fields().run { only(BlueprintResponsive(get("variant").string())) }
            BlueprintKey.AccessibleName -> {
                val words: String = value.string().trim()
                if (words.isEmpty()) value.fail("is empty")
                BlueprintAccessibleName(words)
            }
            BlueprintKey.Description -> BlueprintDescription(value.string())
            BlueprintKey.Progress -> value.option(BlueprintProgress.entries) { it.side }
            BlueprintKey.Variants -> variants(value)
        }

    private fun text(value: BlueprintValue): BlueprintText =
        value.fields().run {
            val text: BlueprintText =
                when (get("kind").option(listOf("fixed", "data")) { it }) {
                    "fixed" ->
                        BlueprintText.Fixed(
                            key = get("key").string(),
                            pieces = find("pieces")?.list().orEmpty().map(::piece),
                            isChosen = find("chosen")?.yes() == true,
                        )
                    else -> BlueprintText.Data(get("name").string(), find("number")?.yes() == true)
                }
            only(text)
        }

    private fun piece(value: BlueprintValue): BlueprintPiece =
        value.fields().run {
            val name: BlueprintValue = get("name")
            if (!Name.matches(name.string())) {
                name.fail(
                    "is `${name.string()}`, and it has to be a name for the code, as `pickup_point`"
                )
            }
            val looks: List<String> =
                listOf("color", "weight", "typography").mapNotNull { find(it)?.words() }
            val words: String = get("words").string()
            if (words.isEmpty()) get("words").fail("is empty")
            val isData: Boolean = find("data")?.yes() == true
            val number: BlueprintValue? = find("number")
            val isNumber: Boolean = number?.yes() == true
            if (isNumber && !isData)
                number.fail("is of a piece without `data`: only data is a number")
            only(
                BlueprintPiece(
                    name = name.string(),
                    words = words,
                    isData = isData,
                    isNumber = isNumber,
                    hasLook = looks.isNotEmpty(),
                    skips = find("skips")?.count() ?: 0,
                )
            )
        }

    private fun variants(value: BlueprintValue): BlueprintVariantMeaning =
        value.fields().run {
            only(
                BlueprintVariantMeaning(
                    selected = find("selected")?.words(),
                    disabled = find("disabled")?.words(),
                    chosenByApp = find("chosenByApp")?.some().orEmpty().map { it.words() }.toSet(),
                )
            )
        }

    private fun room(value: BlueprintValue): BlueprintRoom =
        value.fields().run {
            val tooLong: BlueprintRoom.TooLong =
                get("tooLong").option(BlueprintRoom.TooLong.entries) { it.value }
            only(
                if (tooLong == BlueprintRoom.TooLong.Wrap) BlueprintRoom(PenpotLines.All, tooLong)
                else BlueprintRoom(get("lines").count(), tooLong, find("smallest")?.words())
            )
        }

    private fun click(value: BlueprintValue): BlueprintClick =
        value.fields().run {
            val role: PenpotClickable? =
                find("as")?.option(PenpotClickable.entries.filter { it.value != null }) {
                    it.value.orEmpty()
                }
            val kinds: List<String> =
                listOf("screen", "action", "link", "outside", "missing", "undecided")
            val click: BlueprintClick =
                when (get("kind").option(kinds) { it }) {
                    "screen" -> screenOf(role)
                    "action" -> BlueprintClick.Action(get("description").string(), role)
                    "link" -> BlueprintClick.Link(get("url").string(), role)
                    "outside" -> {
                        val back: BlueprintClick.Screen? =
                            find("back")?.fields()?.run { only(screenOf(role = null)) }
                        // Until somebody says where to, nobody has decided it
                        get("name")
                            .string()
                            .ifBlank { null }
                            ?.let {
                                BlueprintClick.Outside(it, back, role)
                            } ?: BlueprintClick.Undecided(role)
                    }
                    "missing" ->
                        BlueprintClick.Missing(find("name")?.string()?.ifBlank { null }, role)
                    else -> BlueprintClick.Undecided(role)
                }
            only(click)
        }

    /** The screen of a click. Its board says it, so its file isn't needed to find it. */
    private fun BlueprintValue.Fields.screenOf(role: PenpotClickable?): BlueprintClick.Screen {
        find("file")?.string()
        return BlueprintClick.Screen(get("id").string(), get("name").string(), role)
    }

    private fun screen(value: BlueprintValue): BlueprintScreen =
        value.fields().run {
            val outside: BlueprintValue? = find("outside")
            only(
                BlueprintScreen(
                    name = get("name").words(),
                    size = get("size").option(BlueprintScreen.Size.entries) { it.value },
                    opens = get("opens").option(BlueprintScreen.Opens.entries) { it.value },
                    title = find("title")?.string()?.ifBlank { null },
                    state = find("state")?.string()?.ifBlank { null },
                    isOpenedFromOutside = outside != null && (outside.isText || outside.yes()),
                    opener = outside?.takeIf { it.isText }?.words(),
                    isUnderConstruction = find("underConstruction")?.yes() == true,
                )
            )
        }

    private fun field(value: BlueprintValue): BlueprintField =
        value.fields().run {
            only(
                BlueprintField(
                    type = get("type").option(BlueprintField.Type.entries) { it.value },
                    error = find("error")?.string()?.ifBlank { null },
                    focusedVariant = find("focusedVariant")?.string()?.ifBlank { null },
                    errorVariant = find("errorVariant")?.string()?.ifBlank { null },
                    duration = find("duration")?.words(),
                    selectsAll = find("selectAll")?.yes() == true,
                )
            )
        }

    private fun keyboard(value: BlueprintValue): BlueprintKeyboard =
        value.fields().run {
            only(
                BlueprintKeyboard(
                    startsHere = find("startsHere")?.yes() == true,
                    enter = find("enter")?.option(PenpotEnter.entries) { it.value },
                    arrowsStep = find("arrowsStep")?.yes() == true,
                    tabSkips = find("tabSkips")?.yes() == true,
                    keys =
                        find("keys")
                            ?.mapOf(PenpotKey.entries, ::nameOf) { does ->
                                does.option(PenpotKeyAction.entries) { it.value }
                            }
                            .orEmpty(),
                )
            )
        }

    /** The name of a [key] in Blueprint, as `arrowUp` for `arrow-up`. */
    private fun nameOf(key: PenpotKey): String =
        key.value
            .split("-")
            .joinToString("") { it.replaceFirstChar(Char::uppercase) }
            .replaceFirstChar(Char::lowercase)

    private fun effects(value: BlueprintValue): BlueprintEffects =
        value.fields().run {
            val glow: String? =
                find("glow")?.option(PenpotGlow.entries.map { it.value } + ShadowGlow) { it }
            only(
                BlueprintEffects(
                    spins = find("spins")?.yes() == true,
                    glow = PenpotGlow.entries.firstOrNull { it.value == glow },
                    hasShadowOfPicture = glow == ShadowGlow,
                    appears =
                        find("appears")?.option(BlueprintEffects.Appears.entries) { it.value },
                    hover =
                        find("hover")?.some().orEmpty().mapNotNull { one ->
                            one.option(PenpotPictureHover.entries) { it.value }
                        },
                )
            )
        }

    private fun picture(value: BlueprintValue): BlueprintPicture =
        value.fields().run {
            val isData: Boolean = get("kind").option(listOf("fixed", "data")) { it } == "data"
            only(BlueprintPicture(data = if (isData) get("name").string() else null))
        }

    private fun native(value: BlueprintValue): BlueprintNative {
        val systems: List<BlueprintNative.System> =
            value.some().map { system ->
                system.option(BlueprintNative.System.entries) { it.value }
            }
        return BlueprintNative(systems.toSet())
    }
}
