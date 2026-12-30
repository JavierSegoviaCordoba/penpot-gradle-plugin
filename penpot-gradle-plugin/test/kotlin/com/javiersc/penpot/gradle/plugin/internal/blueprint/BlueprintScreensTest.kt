package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotEnter
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField
import com.javiersc.penpot.gradle.plugin.internal.TextFacts
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Change
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Component
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Layer
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.board
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.copy
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.file
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.text
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** What Blueprint says of the screens, as their names and their facts. */
internal class BlueprintScreensTest {

    private fun screen(json: String): Map<String, String> = mapOf("screen" to json)

    private fun click(json: String): Map<String, String> = mapOf("click" to json)

    private val trips: Layer = board("trips", "Trips [wide]")

    private fun shop(vararg layers: Layer): Pair<String, JsonObject> =
        "shop" to file("Shop", listOf(board("home", "Home [wide]", *layers), trips))

    private fun library(vararg components: Component): Pair<String, JsonObject> =
        "library" to file("Library", emptyList(), components.toList())

    // region boards

    private fun nameOf(name: String, screen: String, width: Int = 1440): String =
        screenOf(name, screen, width).first

    /** The name of the board and what it says. */
    private fun screenOf(
        name: String,
        screen: String,
        width: Int = 1440,
    ): Pair<String, List<PenpotFact>> =
        design(
                "shop" to
                    file(
                        "Shop",
                        listOf(
                            board("b", name, says = screen(screen), more = """{"width": $width}""")
                        ),
                    )
            )
            .let { it.name("b") to it.says("b") }

    @Test
    fun `a board has the name, the width and the kind of its screen 1`() {
        nameOf("Frame 1", """{"name": "Trips", "size": "wide", "opens": "page"}""")
            .shouldBe("Trips [wide]")
        nameOf("Share", """{"name": "Share", "size": "narrow", "opens": "sheet"}""")
            .shouldBe("Share (sheet) [narrow]")
        // The name of the board can have all of it already
        nameOf(
                "Share (dialog) [wide]",
                """{"name": "Share (dialog) [wide]", "size": "wide", "opens": "dialog"}""",
            )
            .shouldBe("Share (dialog) [wide]")
        nameOf("Menu", """{"name": "Menu", "size": "narrow", "opens": "drawer"}""")
            .shouldBe("Menu (drawer) [narrow]")
        // The first version of Blueprint had no drawer
        nameOf("Menu (drawer) [narrow]", """{"name": "Menu", "size": "narrow", "opens": "panel"}""")
            .shouldBe("Menu (drawer) [narrow]")
        nameOf("Trips", """{"name": "Trips", "size": "both", "opens": "page"}""", width = 390)
            .shouldBe("Trips [narrow]")
        nameOf("Trips", """{"name": "Trips", "size": "both", "opens": "page"}""")
            .shouldBe("Trips [wide]")
    }

    @Test
    fun `a board has its state and what else its screen is 1`() {
        screenOf(
                "Orders · Paid [wide]",
                """{"name": "Orders", "size": "wide", "opens": "page", "state": "Paid"}""",
            )
            .shouldBe("Orders · Paid [wide]" to listOf(PenpotScreenFact.State("Orders", "Paid")))
        screenOf(
                "Orders",
                """{"name": "Orders", "size": "wide", "opens": "page", "title": "My orders",
                    "outside": true, "underConstruction": true}""",
            )
            .shouldBe(
                "Orders [wide]" to
                    listOf(
                        PenpotScreenFact.Title("My orders"),
                        PenpotScreenFact.OpenedFromOutside(),
                        PenpotScreenFact.UnderConstruction,
                    )
            )
        screenOf(
                "Orders",
                """{"name": "Orders", "size": "wide", "opens": "page",
                    "outside": "A link of an email", "underConstruction": true}""",
            )
            .shouldBe(
                "Orders [wide]" to
                    listOf(
                        PenpotScreenFact.OpenedFromOutside("A link of an email"),
                        PenpotScreenFact.UnderConstruction,
                    )
            )
    }

    @Test
    fun `a panel whose board says that it is a drawer is told 1`() {
        fun notes(opens: String): List<BlueprintNote> =
            design(
                    "shop" to
                        file(
                            "Shop",
                            listOf(
                                board(
                                    "menu",
                                    "Menu (drawer) [narrow]",
                                    says =
                                        screen(
                                            """{"name": "Menu", "size": "narrow", "opens": "$opens"}"""
                                        ),
                                )
                            ),
                        )
                )
                .notes
        notes("drawer").shouldBeEmpty()
        val note: BlueprintNote = notes("panel").single()
        note.isFault.shouldBe(false)
        note.message.shouldBe(
            "`screen.opens` is `panel`, and the name of its board says that it is a drawer, so it " +
                "opens at the start side: choose `drawer`, or take `(drawer)` out of its name"
        )
    }

    @Test
    fun `a board that isn't a screen is skipped, and a click to it is a fault 1`() {
        val star: Layer = board("star", "star", says = click("""{"kind": "undecided"}"""))
        fun go(id: String): Map<String, String> =
            click("""{"kind": "screen", "id": "$id", "name": "Icons"}""")
        val back = """{"id": "icons", "name": "Icons"}"""
        val design: BlueprintDesign =
            design(
                "shop" to
                    file(
                        "Shop",
                        listOf(
                            board(
                                "home",
                                "Home [wide]",
                                board("go", "go", says = go("icons")),
                                board("trip", "trip", says = go("trips")),
                                board(
                                    "help",
                                    "help",
                                    says =
                                        click(
                                            """{"kind": "outside", "name": "Help", "back": $back}"""
                                        ),
                                ),
                            ),
                            trips,
                            // Its name says that it is a screen, and Blueprint goes first
                            board(
                                "icons",
                                "Icons [wide]",
                                board("late", "late", says = click("""{"kind": "undecided"}""")),
                                says = screen("null"),
                            ),
                            board("notes", "Notes", says = screen("null")),
                        ),
                        listOf(Component(star, "Star")),
                    )
            )
        design.tops("shop").shouldContainExactlyInAnyOrder("home", "trips", "star")
        design.componentSays("star").shouldContainExactly(PenpotFact.Click())
        design.says("trip").shouldContainExactly(PenpotDestination.Screen("Trips"))
        design.notes
            .map { it.layer to it.isFault }
            .shouldContainExactlyInAnyOrder(
                "Home [wide] > go" to true,
                "Home [wide] > help" to true,
            )
        design.notes
            .first()
            .message
            .shouldBe(
                "its click goes to `Icons [wide]`, and Blueprint says that it isn't a screen: " +
                    "choose another one, or turn off `Not a screen` in that board"
            )
    }

    // endregion

    // region clicks

    @Test
    fun `a click leaves the app, or goes to a screen that isn't drawn 1`() {
        val back = """{"id": "trips", "name": "Trips"}"""
        val link: Layer =
            board("link", "link", says = click("""{"kind": "missing", "name": "Refunds"}"""))
        val design: BlueprintDesign =
            design(
                library(Component(link, "Link")),
                shop(
                    board(
                        "help",
                        "help",
                        says =
                            click("""{"kind": "outside", "name": "Help center", "back": $back}"""),
                    ),
                    text(
                        "terms",
                        "terms",
                        "Terms",
                        says = click("""{"kind": "outside", "name": "Terms"}"""),
                    ),
                    board("refund", "refund", says = click("""{"kind": "missing"}""")),
                    board("late", "late", says = click("""{"kind": "outside", "name": ""}""")),
                    copy("same", "same", link),
                    copy(
                        "own",
                        "own",
                        link,
                        says = click("""{"kind": "outside", "name": "Bank"}"""),
                    ),
                ),
            )
        design
            .says("help")
            .shouldContainExactly(
                PenpotDestination.Outside("Help center"),
                PenpotDestination.Screen("Trips"),
            )
        design.says("terms").shouldContainExactly(PenpotDestination.Outside("Terms"))
        design.says("refund").shouldContainExactly(PenpotDestination.Missing())
        design
            .componentSays("link")
            .shouldContainExactly(PenpotFact.Click(), PenpotDestination.Missing("Refunds"))
        design.says("same").shouldBeEmpty()
        design.says("own").shouldContainExactly(PenpotDestination.Outside("Bank"))
        design.notes.map { it.layer }.shouldContainExactly("Home [wide] > late")
    }

    @Test
    fun `a click goes to the board that it says, of any file, whatever its name is 1`() {
        val design: BlueprintDesign =
            design(
                shop(
                    text(
                        "help",
                        "help",
                        "Help",
                        says = click("""{"kind": "screen", "id": "trips", "name": "Old name"}"""),
                    ),
                    board(
                        "card",
                        "card",
                        says =
                            click(
                                """{"kind": "screen", "id": "paid", "name": "Orders", "file": "pay"}"""
                            ),
                    ),
                    board(
                        "gone",
                        "gone",
                        says =
                            click(
                                """{"kind": "screen", "id": "x", "name": "Gone (dialog) [wide]"}"""
                            ),
                    ),
                ),
                "pay" to
                    file(
                        "Pay",
                        listOf(
                            board(
                                "paid",
                                "Frame 7",
                                says =
                                    screen(
                                        """{"name": "Orders", "size": "wide", "opens": "page", "state": "Paid"}"""
                                    ),
                            )
                        ),
                    ),
            )
        design.says("help").shouldContainExactly(PenpotDestination.Screen("Trips"))
        design.says("card").shouldContainExactly(PenpotDestination.Screen("Orders", "Paid"))
        // The generation says that it goes nowhere
        design.says("gone").shouldContainExactly(PenpotDestination.Screen("Gone"))
        design.notes.shouldBeEmpty()
    }

    @Test
    fun `an undecided click goes where the prototype says 1`() {
        fun link(action: String): String =
            """{"interactions": [{"eventType": "click", "actionType": $action}]}"""
        val toTrips: String = link(""""navigate", "destination": "trips"""")
        val undecided: Map<String, String> = click("""{"kind": "undecided"}""")
        fun row(id: String, more: String): Layer = board(id, id, says = undecided, more = more)
        val go = """{"kind": "screen", "id": "trips", "name": "Trips"}"""
        val button: Layer = board("button", "button", says = click(go))
        val header: Layer = board("header", "header", board("back", "back", says = click(go)))
        val design: BlueprintDesign =
            design(
                library(Component(button, "Button"), Component(header, "Header")),
                "shop" to
                    file(
                        "Shop",
                        listOf(
                            board(
                                "home",
                                "Home [wide]",
                                row("linked", toTrips),
                                row("overlay", link(""""open-overlay", "destination": "trips"""")),
                                row("previous", link(""""prev-screen"""")),
                                row("close", link(""""close-overlay"""")),
                                copy("own", "own", button, says = undecided, more = toTrips),
                                // They go nowhere, so somebody has to decide
                                row("gone", link(""""navigate", "destination": "x"""")),
                                row("icon", link(""""navigate", "destination": "icons"""")),
                                row("web", link(""""open-url", "url": "https://example.com"""")),
                                row("hover", toTrips.replace("click", "mouse-enter")),
                                copy("none", "none", button, says = undecided),
                                copy(
                                    "top",
                                    "top",
                                    header,
                                    changes = mapOf("back" to Change(says = undecided)),
                                ),
                            ),
                            trips,
                            board("icons", "Icons", says = screen("null")),
                        ),
                    ),
            )
        design.notes
            .map { it.layer.substringAfter(" > ") }
            .shouldContainExactlyInAnyOrder("gone", "icon", "web", "hover", "none", "top > back")
        design.says("linked").shouldBeEmpty()
        design.says("own").shouldBeEmpty()
    }

    @Test
    fun `a click does something in the app 1`() {
        val design: BlueprintDesign =
            design(
                shop(
                    board(
                        "send",
                        "send",
                        says = click("""{"kind": "action", "description": "sends\n a code"}"""),
                    ),
                    board(
                        "terms",
                        "terms",
                        says = click("""{"kind": "link", "url": "https://example.com/terms"}"""),
                    ),
                    board("late", "late", says = click("""{"kind": "undecided"}""")),
                )
            )
        design.says("send").shouldContainExactly(PenpotDestination.Action("sends a code"))
        design
            .says("terms")
            .shouldContainExactly(PenpotDestination.Action("opens https://example.com/terms"))
        design.notes
            .map { it.text }
            .shouldContainExactly(
                "`Home [wide] > late` of the Penpot file `Shop`: nobody has decided what its " +
                    "click does: choose its screen, or what the app does"
            )
    }

    @Test
    fun `a copy only says what its component doesn't 1`() {
        val button: Layer =
            board(
                "button",
                "button",
                says = click("""{"kind": "action", "description": "saves"}"""),
            )
        val tab: Layer = board("tab", "tab", says = click("""{"kind": "undecided", "as": "tab"}"""))
        val plain: Layer = board("plain", "plain")
        val go = """{"kind": "screen", "id": "trips", "name": "Trips"}"""
        val design: BlueprintDesign =
            design(
                library(
                    Component(button, "Button"),
                    Component(tab, "Tab"),
                    Component(plain, "Plain"),
                ),
                shop(
                    copy("save", "save", button),
                    copy("go", "go", button, says = click(go)),
                    copy("trips-tab", "trips", tab, says = click(go)),
                    copy("card", "card", plain, says = click(go)),
                    copy("still", "still", button, says = click("null")),
                ),
            )
        design.componentSays("button").shouldContainExactly(PenpotFact.Click())
        design.says("save").shouldContainExactly(PenpotDestination.Action("saves"))
        design.says("go").shouldContainExactly(PenpotDestination.Screen("Trips"))
        design.says("trips-tab").shouldContainExactly(PenpotDestination.Screen("Trips"))
        design
            .says("card")
            .shouldContainExactly(PenpotFact.Click(), PenpotDestination.Screen("Trips"))
        design.says("still").shouldContainExactly(PenpotFact.NotClicked)
        design.notes.shouldBeEmpty()
    }

    @Test
    fun `a layer of a copy goes to its own screen, and the others are as in the component 1`() {
        val header: Layer =
            board(
                "header",
                "header",
                board("back", "back", says = click("""{"kind": "undecided"}""")),
                board("help", "help", says = click("""{"kind": "undecided"}""")),
            )
        val design: BlueprintDesign =
            design(
                library(Component(header, "Header")),
                shop(
                    copy(
                        "top",
                        "top",
                        header,
                        changes =
                            mapOf(
                                "back" to
                                    Change(
                                        says =
                                            click(
                                                """{"kind": "screen", "id": "trips", "name": "Trips"}"""
                                            )
                                    )
                            ),
                    )
                ),
            )
        design.says("back").shouldContainExactly(PenpotFact.Click())
        design
            .says("top-back")
            .shouldContainExactly(PenpotDestination.Screen("Trips"), PenpotFact.Click())
        design.says("top-help").shouldContainExactly(PenpotFact.Click())
    }

    @Test
    fun `a copy can't take away what its component says 1`() {
        val field: Layer =
            board(
                "field",
                "field",
                says =
                    mapOf(
                        "field" to """{"type": "text", "selectAll": true}""",
                        "keyboard" to """{"enter": "next", "tabSkips": true}""",
                    ),
            )
        val design: BlueprintDesign =
            design(
                library(Component(field, "Field")),
                shop(
                    copy(
                        "email",
                        "email",
                        field,
                        says =
                            mapOf(
                                "field" to """{"type": "password"}""",
                                "keyboard" to """{"enter": "submit"}""",
                            ),
                    )
                ),
            )
        design
            .says("email")
            .shouldContainExactly(
                PenpotFact.Field(PenpotTextField.Password),
                PenpotFact.Enter(PenpotEnter.Submit),
            )
        design.notes
            .map { it.message }
            .shouldContainExactly(
                "its `field` takes away what its component says, `field.selectAll`, and a copy " +
                    "can only add to it: change the component, or use another one"
            )
    }

    // endregion

    // region texts

    private fun fixed(key: String, vararg data: Pair<String, String>): Map<String, String> {
        val pieces: String = data.joinToString { (name, words) ->
            """{"name": "$name", "words": "$words", "data": true}"""
        }
        return mapOf("text" to """{"kind": "fixed", "key": "$key", "pieces": [$pieces]}""")
    }

    @Test
    fun `a text is a string with its data, or data 1`() {
        val design: BlueprintDesign =
            design(
                shop(
                    text("a", "a", "Pay now", says = fixed("payment.pay_now")),
                    text("b", "b", "Hello", says = fixed("")),
                    text(
                        "c",
                        "c",
                        "Jane Doe",
                        says = mapOf("text" to """{"kind": "data", "name": "name"}"""),
                    ),
                    text(
                        "d",
                        "d",
                        "12 of 20 seats at North gate",
                        says =
                            fixed(
                                "seats.left",
                                "taken" to "12",
                                "total" to "20",
                                "pickup_point" to "North gate",
                            ),
                    ),
                    text("e", "e", "Hello", says = fixed("", "name" to "Jane")),
                    text("f", "f", "Hello", says = fixed("Not a key")),
                )
            )
        design.says("a").shouldContainExactly(TextFacts.key("payment_pay_now"))
        design.says("b").shouldContainExactly(TextFacts.Fixed)
        design.says("c").shouldContainExactly(TextFacts.Data)
        design
            .says("d")
            .shouldContainExactly(
                TextFacts.form("{taken} of {total} seats at {pickup point}", key = "seats_left")
            )
        design.notes
            .map { it.layer }
            .distinct()
            .shouldContainExactlyInAnyOrder("Home [wide] > e", "Home [wide] > f")
    }

    @Test
    fun `the app chooses a text among several strings, also in the copies 1`() {
        fun chosen(key: String): Map<String, String> =
            mapOf("text" to """{"kind": "fixed", "key": "$key", "chosen": true}""")
        val chip: Layer =
            board("chip", "chip", text("label", "label", "Paid", says = chosen("status.paid")))
        val design: BlueprintDesign =
            design(
                library(Component(chip, "Chip")),
                shop(
                    text("a", "a", "Paid", says = chosen("")),
                    copy("same", "same", chip),
                    copy(
                        "other",
                        "other",
                        chip,
                        changes = mapOf("label" to Change(words = "Pending")),
                    ),
                    copy(
                        "amount",
                        "amount",
                        chip,
                        changes = mapOf("label" to Change(words = "50.00 €")),
                    ),
                    copy(
                        "number",
                        "number",
                        chip,
                        changes = mapOf("label" to Change(words = "2 left")),
                    ),
                    copy(
                        "own",
                        "own",
                        chip,
                        changes =
                            mapOf(
                                "label" to Change(words = "Refunded", says = chosen("status.back"))
                            ),
                    ),
                ),
            )
        design.says("a").shouldContainExactly(TextFacts.Chosen)
        design.says("label").shouldContainExactly(TextFacts.key("status_paid", isChosen = true))
        design
            .says("same-label")
            .shouldContainExactly(TextFacts.key("status_paid", isChosen = true))
        design.says("other-label").shouldContainExactly(TextFacts.Chosen)
        design.says("amount-label").shouldContainExactly(TextFacts.Data)
        design.says("number-label").shouldContainExactly(TextFacts.Data)
        design.says("own-label").shouldContainExactly(TextFacts.key("status_back", isChosen = true))
        design.notes.map { it.layer }.shouldContainExactly("Home [wide] > number > label")
    }

    @Test
    fun `a string that changes with a number has its two texts 1`() {
        fun seats(number: String): Map<String, String> =
            mapOf(
                "text" to
                    """{"kind": "fixed", "key": "seats", "pieces": [
                        {"name": "count", "words": "3", "data": true$number}]}"""
            )
        val design: BlueprintDesign =
            design(
                "shop" to
                    file(
                        "Shop",
                        listOf(
                            board(
                                "home",
                                "Home [wide]",
                                text("a", "a", "3 seats", says = seats(", \"number\": true")),
                                text("b", "b", "3 seats", says = seats("")),
                            )
                        ),
                        data =
                            mapOf(
                                "string:seats" to
                                    """{"en": {"one": "{count} seat", "other": "{count} <b>seats</b>"}}"""
                            ),
                    )
            )
        design
            .says("a")
            .shouldContainExactly(
                TextFacts.form(
                    "{count} seats",
                    one = "{count} seat",
                    key = "seats",
                    numbers = listOf("count"),
                )
            )
        // Nothing says which number chooses the text of the other one
        design.notes.single().run {
            layer.shouldBe("Home [wide] > b")
            message.shouldContain("no piece of")
        }
    }

    @Test
    fun `a text of a copy with other words is another string, unless only its data changes 1`() {
        val main: Layer =
            board(
                "main",
                "main",
                text("title", "title", "Trips", says = fixed("trips.title")),
                text("seats", "seats", "3 seats", says = fixed("seats", "count" to "3")),
            )
        val design: BlueprintDesign =
            design(
                library(Component(main, "Card")),
                shop(
                    copy("same", "same", main),
                    copy(
                        "other",
                        "other",
                        main,
                        changes =
                            mapOf(
                                "title" to Change(words = "Orders"),
                                "seats" to Change(words = "8 seats"),
                            ),
                    ),
                    copy(
                        "own",
                        "own",
                        main,
                        changes =
                            mapOf(
                                "title" to Change(words = "Orders", says = fixed("orders.title"))
                            ),
                    ),
                ),
            )
        design.says("title").shouldContainExactly(TextFacts.key("trips_title"))
        design.says("same-title").shouldContainExactly(TextFacts.key("trips_title"))
        design.says("other-title").shouldContainExactly(TextFacts.Fixed)
        design
            .says("other-seats")
            .shouldContainExactly(TextFacts.form("{count} seats", key = "seats"))
        design.says("own-title").shouldContainExactly(TextFacts.key("orders_title"))
    }

    @Test
    fun `the words of a copy with an amount or a number are of the app 1`() {
        val main: Layer = board("main", "main", text("label", "label", "All", says = fixed("")))
        fun chip(id: String, words: String): Layer =
            copy(id, id, main, changes = mapOf("label" to Change(words = words)))
        val design: BlueprintDesign =
            design(
                library(Component(main, "Chip")),
                shop(chip("amount", "50.00 €"), chip("day", "Day 2"), chip("open", "Open")),
            )
        design.says("amount-label").shouldContainExactly(TextFacts.Data)
        design.says("day-label").shouldContainExactly(TextFacts.Data)
        design.says("open-label").shouldContainExactly(TextFacts.Fixed)
        design.notes
            .map { it.isFault to it.message }
            .shouldContainExactly(
                false to
                    "its component says that it is fixed, and the words of this copy, `Day 2`, have " +
                        "a number or a quote, so the app gives them: say that it is data, or " +
                        "choose its string, with what changes in it as data"
            )
    }

    @Test
    fun `a text of a copy that is data takes the place of what its component says 1`() {
        val main: Layer = board("main", "main", text("title", "title", "Trips", says = fixed("")))
        val design: BlueprintDesign =
            design(
                library(Component(main, "Card")),
                shop(
                    copy(
                        "own",
                        "own",
                        main,
                        changes =
                            mapOf(
                                "title" to
                                    Change(
                                        says =
                                            mapOf(
                                                "text" to """{"kind": "data", "name": "title"}""",
                                                "room" to """{"lines": 2, "tooLong": "ellipsis"}""",
                                            )
                                    )
                            ),
                    )
                ),
            )
        design.says("own-title").shouldContainExactly(TextFacts.Data)
        design.says("own").shouldContainExactly(PenpotFact.Lines(2, "title"))
    }

    @Test
    fun `the lines of a text of a copy inside another one are of the inner copy 1`() {
        val cell: Layer = board("cell", "cell", text("value", "value", "Cash and banks"))
        val table: Layer = board("table", "table", copy("first", "first", cell))
        val lines: Change =
            Change(says = mapOf("room" to """{"lines": 2, "tooLong": "ellipsis"}"""))
        val design: BlueprintDesign =
            design(
                library(Component(cell, "Cell"), Component(table, "Table")),
                shop(copy("sums", "sums", table, changes = mapOf("value" to lines))),
            )
        design.says("sums").shouldBeEmpty()
        design.says("sums-first").shouldContainExactly(PenpotFact.Lines(2, "value"))
    }

    // endregion

    @Test
    fun `nobody is told of what is in a draft, but it has to be readable 1`() {
        design(
                "shop" to
                    file(
                        "Shop",
                        listOf(
                            board(
                                "draft",
                                "Old ideas",
                                board("late", "late", says = click("""{"kind": "undecided"}""")),
                            )
                        ),
                    )
            )
            .notes
            .shouldBeEmpty()
    }
}
