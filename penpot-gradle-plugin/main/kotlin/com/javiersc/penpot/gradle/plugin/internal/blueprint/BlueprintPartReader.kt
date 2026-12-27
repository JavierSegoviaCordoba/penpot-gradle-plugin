package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotEnter
import com.javiersc.penpot.gradle.plugin.internal.PenpotGlow

/**
 * Reads each part of a layer with the format of Penpot Blueprint:
 * https://github.com/JavierSegoviaCordoba/penpot-blueprint/blob/main/docs/format.md
 */
internal object BlueprintPartReader {

    /** The name of a piece of a text, as `count` or `pickup_point`. */
    private val Name: Regex = Regex("[a-zA-Z][a-zA-Z0-9_]*")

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
            BlueprintKey.SystemBar -> value.option(BlueprintSystemBar.entries) { it.value }
            BlueprintKey.Responsive ->
                value.fields().run { only(BlueprintResponsive(get("variant").string())) }
            BlueprintKey.Description -> BlueprintDescription(value.string())
        }

    private fun text(value: BlueprintValue): BlueprintText =
        value.fields().run {
            val text: BlueprintText =
                when (get("kind").option(listOf("fixed", "data")) { it }) {
                    "fixed" ->
                        BlueprintText.Fixed(
                            key = get("key").string(),
                            pieces = find("pieces")?.list().orEmpty().map(::piece),
                        )
                    else -> BlueprintText.Data(get("name").string())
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
            only(
                BlueprintPiece(
                    name = name.string(),
                    words = words,
                    isData = find("data")?.yes() == true,
                    hasLook = looks.isNotEmpty(),
                )
            )
        }

    private fun room(value: BlueprintValue): BlueprintRoom =
        value.fields().run {
            only(
                BlueprintRoom(
                    lines = get("lines").count(),
                    tooLong = get("tooLong").option(BlueprintRoom.TooLong.entries) { it.value },
                )
            )
        }

    private fun click(value: BlueprintValue): BlueprintClick =
        value.fields().run {
            val role: PenpotClickable? =
                find("as")?.option(PenpotClickable.entries.filter { it.value != null }) {
                    it.value.orEmpty()
                }
            val kinds: List<String> = listOf("screen", "action", "link", "undecided")
            val click: BlueprintClick =
                when (get("kind").option(kinds) { it }) {
                    "screen" -> {
                        // Its board says the screen, so its file isn't needed to find it
                        find("file")?.string()
                        BlueprintClick.Screen(get("id").string(), get("name").string(), role)
                    }
                    "action" -> BlueprintClick.Action(get("description").string(), role)
                    "link" -> BlueprintClick.Link(get("url").string(), role)
                    else -> BlueprintClick.Undecided(role)
                }
            only(click)
        }

    private fun screen(value: BlueprintValue): BlueprintScreen =
        value.fields().run {
            only(
                BlueprintScreen(
                    name = get("name").words(),
                    size = get("size").option(BlueprintScreen.Size.entries) { it.value },
                    opens = get("opens").option(BlueprintScreen.Opens.entries) { it.value },
                    title = find("title")?.string()?.ifBlank { null },
                    state = find("state")?.string()?.ifBlank { null },
                    isOpenedFromOutside = find("outside")?.yes() == true,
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
                )
            )
        }

    private fun effects(value: BlueprintValue): BlueprintEffects =
        value.fields().run {
            only(
                BlueprintEffects(
                    spins = find("spins")?.yes() == true,
                    glow = find("glow")?.option(PenpotGlow.entries) { it.value },
                    appears =
                        find("appears")?.option(BlueprintEffects.Appears.entries) { it.value },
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
            value.list().map { system ->
                system.option(BlueprintNative.System.entries) { it.value }
            }
        if (systems.isEmpty()) value.fail("has no system: write one, or remove it")
        return BlueprintNative(systems.toSet())
    }
}
