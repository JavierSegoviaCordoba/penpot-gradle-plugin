package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.apis
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.button
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.clicked
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.clickedButton
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.copy
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.generate
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.list
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.messages
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.resources
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.screen
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.section
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.text
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.texts
import com.javiersc.penpot.gradle.plugin.internal.StringsFixture.tokens
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The screens whose fixed texts are strings of the resources of Compose. */
internal class PenpotStringsTest {

    @Test
    fun `without the resources the texts are parameters 1`() {
        val generated: PenpotGeneratedScreens =
            generate(screen("Home", copy("save", "Save")), resources = null)
        generated.strings.shouldBeNull()
        generated.files.shouldNotContainKey(PenpotStrings.File)
        generated.files.getValue("HomeScreen.kt").shouldContain("label: String,")
        generated.samples().shouldContain("label = \"Save\",")
    }

    @Test
    fun `the fixed texts are strings and the data is parameters 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    text("title", "Trips"),
                    text("hint", "Choose a trip to see who travels in it."),
                    text("total", "1,250.00 €"),
                    text("city", "Lisbon", says = TextFacts.Data),
                    copy("save", "Save"),
                    copy("cancel", "Cancel"),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.texts.shouldBe(
            mapOf(
                "cancel" to "Cancel",
                "save" to "Save",
                "trips_hint" to "Choose a trip to see who travels in it.",
                "trips_title" to "Trips",
            )
        )
        val screen: String = generated.files.getValue("TripsScreen.kt")
        screen.shouldContain("import com.example.resources.Res\n")
        screen.shouldContain("import com.example.resources.save\n")
        screen.shouldContain("label = penpotString(Res.string.save),")
        screen.shouldContain("text = penpotString(Res.string.trips_title),")
        screen.shouldContain("city: String,")
        screen.shouldContain("total: String,")
        screen.shouldNotContain("label: String")
        screen.shouldNotContain("\u0004")
        generated.samples().run {
            shouldContain("city = \"Lisbon\",")
            shouldNotContain("Save")
        }
        generated.files.getValue(PenpotStrings.File).shouldContain("LocalPenpotLongStrings")
    }

    @Test
    fun `a text with data is a string with parameters 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    text(
                        "seats",
                        "12 of 48 seats",
                        says =
                            TextFacts.form(
                                "{taken} of {total} seats",
                                numbers = listOf("taken", "total"),
                            ),
                    ),
                    text(
                        "nights",
                        "3 nights",
                        says =
                            TextFacts.form(
                                "{count} nights",
                                one = "{count} night",
                                numbers = listOf("count"),
                            ),
                    ),
                    text("guide", "With Jane", says = TextFacts.form("With {name}")),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.strings
            ?.entries
            .orEmpty()
            .map { Triple(it.key, it.one, it.text) }
            .shouldContainExactly(
                Triple("trips_guide", null, "With %1\$s"),
                Triple("trips_nights", "%1\$d night", "%1\$d nights"),
                Triple("trips_seats", null, "%1\$d of %2\$d seats"),
            )
        generated.files.getValue("TripsScreen.kt").run {
            shouldContain("seatsTaken: Int,")
            shouldContain("seatsTotal: Int,")
            shouldContain("nightsCount: Int,")
            shouldContain("guideName: String,")
            shouldContain("penpotString(Res.string.trips_seats, seatsTaken, seatsTotal)")
            shouldContain("penpotPlural(Res.plurals.trips_nights, nightsCount, nightsCount)")
        }
        generated.samples().run {
            shouldContain("seatsTaken = 12,")
            shouldContain("nightsCount = 3,")
            shouldContain("guideName = \"Jane\",")
        }
    }

    @Test
    fun `a text that isn't as the design says is a violation 1`() {
        generate(
                screen(
                    "Trips",
                    text("seats", "Full", says = TextFacts.form("{taken} of {total} seats")),
                )
            )
            .messages
            .shouldContain(
                "Trips [narrow]: `seats` says `Full`, which isn't as its string, `{taken} " +
                    "of {total} seats`: write the same one in both"
            )
        generate(
                screen(
                    "Trips",
                    text(
                        "seats",
                        "Two seats",
                        says =
                            TextFacts.form(
                                "{count} seats",
                                one = "{count} seat",
                                numbers = listOf("count"),
                            ),
                    ),
                )
            )
            .messages
            .first()
            .shouldContain("whose number `count` is `Two`: write a whole number")
    }

    @Test
    fun `words with a number are a parameter that is reported 1`() {
        val generated: PenpotGeneratedScreens =
            generate(screen("Trips", text("step", "Step 2 of 4")))
        generated.messages.shouldBeEmpty()
        generated.texts.shouldBe(emptyMap())
        generated.strings
            ?.undecided
            .orEmpty()
            .shouldContainExactly("Trips [narrow]: `step` says `Step 2 of 4`, and in 1 more board")
        generated.files.getValue("TripsScreen.kt").shouldContain("step: String,")
    }

    @Test
    fun `digits are words unless the design says that they are a number 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    text("seats", "12", says = TextFacts.Number),
                    text("code", "12", says = TextFacts.Data),
                    text("gate", "Gate 4", says = TextFacts.form("Gate {gate}")),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.files.getValue("TripsScreen.kt").run {
            shouldContain("seats: Int,")
            shouldContain("text = seats.toString(),")
            shouldContain("code: String,")
            shouldContain("gateGate: String,")
        }
        generated.samples().run {
            shouldContain("seats = 12,")
            shouldContain("code = \"12\",")
            shouldContain("gateGate = \"4\",")
        }
        generate(screen("Trips", text("seats", "Twelve", says = TextFacts.Number)))
            .messages
            .first()
            .shouldContain("is a number, and its text is `Twelve`: write a whole number")
    }

    @Test
    fun `an option is a parameter whose sample is a string 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    copy("status", "Paid", "Status / chip", mainSays = TextFacts.Chosen),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.texts.shouldBe(mapOf("paid" to "Paid"))
        generated.files.getValue("TripsScreen.kt").run {
            shouldContain("label: String,")
            shouldNotContain("Res")
        }
        generated.samples().run {
            shouldContain("import com.example.resources.paid\n")
            shouldContain("label = penpotString(Res.string.paid),")
        }
    }

    @Test
    fun `the states of a screen share its strings 1`() {
        val hint = "Choose a trip to see who travels in it."
        val generated: PenpotGeneratedScreens =
            generate(
                screen("Trips", text("hint", hint)),
                screen(
                    "Trips - Empty",
                    text("hint", hint),
                    text("message", "You have no trips yet, so add one."),
                ),
                screen("Trips - Error", text("hint", "The trips didn't load, so try it again.")),
            )
        generated.messages.shouldBeEmpty()
        generated.texts.shouldBe(
            mapOf(
                "trips_empty_message" to "You have no trips yet, so add one.",
                "trips_error_hint" to "The trips didn't load, so try it again.",
                "trips_hint" to hint,
            )
        )
    }

    @Test
    fun `two texts with one key are a violation 1`() {
        // Another sign isn't in the key
        generate(screen("Trips", copy("save", "Save"), copy("other", "Save…")))
            .messages
            .shouldContainExactly(
                "Trips: the string `save` has different texts, `Save` in `Trips`: `save › " +
                    "label` and `Save…` in `Trips`: `other › label`: write the same one, or " +
                    "give one its own key, as `text.key: trips.save`"
            )
        // Its text gives it one
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    copy("save", "Save"),
                    copy("other", "Save…", says = TextFacts.key("trips_save")),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.texts.shouldBe(mapOf("save" to "Save", "trips_save" to "Save…"))
    }

    @Test
    fun `layers with the same name have the key of their copies 1`() {
        fun hint(copy: String, text: String): String = copy(copy, text)
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    hint("first", "The trips that leave in less than a week."),
                    hint("second", "The trips that nobody has paid yet, by date."),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.texts.keys
            .toList()
            .shouldContainExactly("trips_first_label", "trips_second_label")
    }

    @Test
    fun `the fixed options of a list are strings if the design says it, and are reported without it 1`() {
        fun rows(says: PenpotFact? = null): Array<String> =
            arrayOf(
                copy("tab", "Trips", mainSays = says),
                copy("tab-2", "Payments", mainSays = says),
                copy("tab-3", "12", mainSays = says),
            )
        val data: PenpotGeneratedScreens = generate(screen("Home", list(*rows())))
        data.messages.shouldBeEmpty()
        data.texts.shouldBe(emptyMap())
        data.strings
            ?.lists
            .orEmpty()
            .shouldContainExactly("`Actions / button`: `label` has 2 texts, as `Trips`, `Payments`")
        val fixed: PenpotGeneratedScreens = generate(screen("Home", list(*rows(TextFacts.Fixed))))
        fixed.messages.shouldBeEmpty()
        fixed.texts.shouldBe(mapOf("payments" to "Payments", "text_12" to "12", "trips" to "Trips"))
        fixed.strings?.lists.orEmpty().shouldBeEmpty()
        generate(screen("Home", list(*rows(TextFacts.Data))))
            .strings
            ?.lists
            .orEmpty()
            .shouldBeEmpty()
    }

    @Test
    fun `the texts of the items of a list are their keys 1`() {
        val plan: String = "Every change of the plan, day by day"
        val price: String = "The price of each trip and its seats"
        val items: String =
            list(text("label", plan, TextFacts.Fixed), text("label", price, TextFacts.Fixed))
        val generated: PenpotGeneratedScreens = generate(screen("Home", items))
        generated.messages.shouldBeEmpty()
        generated.texts.shouldBe(
            mapOf("every_change_of_the_plan_day" to plan, "the_price_of_each_trip_and" to price)
        )
    }

    @Test
    fun `the report has the strings that look like a name 1`() {
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    text("guide", "Jane Doe"),
                    text("leader", "Jane Doe", says = TextFacts.Fixed),
                    text("title", "All your trips"),
                    text("caption", "NEXT TRIP"),
                    copy("save", "Save"),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.strings
            ?.names
            .orEmpty()
            .shouldContainExactly("Trips [narrow]: `guide` says `Jane Doe`, and in 1 more board")
    }

    @Test
    fun `the report has the layers that could be data and the words of several places 1`() {
        val names: List<String> = listOf("Lisbon", "Porto", "Madrid", "Paris", "Rome", "Vienna")
        val generated: PenpotGeneratedScreens =
            generate(
                screen(
                    "Trips",
                    *names.map { copy(it.lowercase(), it) }.toTypedArray(),
                    copy("open", "Open", mainSays = TextFacts.Fixed),
                    copy("status", "Open", "Status / chip"),
                )
            )
        generated.messages.shouldBeEmpty()
        generated.strings
            ?.review
            .orEmpty()
            .shouldContainExactly(
                "`Actions / button`: `label` has 6 texts, as `Lisbon`, `Madrid`, `Paris`, `Porto`"
            )
        generated.strings
            ?.roles
            .orEmpty()
            .shouldContainExactly("`open` is `Actions / button › label`, `Status / chip › label`")
    }

    @Test
    fun `copies with the same name whose clicks say other texts are told apart 1`() {
        clicked(section("trips", "See all"), section("notes", "Add")).shouldBeEmpty()
        clicked(
                section("trips", "See all", copy = "trips head"),
                section("notes", "Add", copy = "notes head"),
            )
            .shouldBeEmpty()
    }

    @Test
    fun `copies with the same name whose clicks draw other icons or go to other screens are told apart 1`() {
        clicked(section("trips", "Open", icon = "pencil"), section("notes", "Open", icon = "bin"))
            .shouldBeEmpty()
        clicked(section("trips", "Open", link = "Trips"), section("notes", "Open", link = "Notes"))
            .shouldBeEmpty()
    }

    @Test
    fun `copies with the same name whose clicks do the same are one callback 1`() {
        // The prototype links only the first one
        clicked(
                section("trips", "Open", icon = "pencil", link = "Trips"),
                section("notes", "Open", icon = "pencil"),
            )
            .shouldBeEmpty()
        // A click that isn't drawn does nothing
        clicked(section("trips", "See all"), section("notes", "Add", hidden = true)).shouldBeEmpty()
    }

    @Test
    fun `copies whose boards don't tell them apart are numbered 1`() {
        fun button(label: String): String = copy("primary", label)
        clicked(
                button("Unify"),
                """
                {
                  "name": "row", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                  "children": [${button("Create")}]
                }
                """,
            )
            .shouldBeEmpty()
    }

    @Test
    fun `a click on a layer of a copy is told apart by what that layer draws 1`() {
        fun button(icon: String): String =
            """
            {
              "name": "$icon section", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
              "children": [{
                "name": "open", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "copy": { "component": "Actions / button", "group": "Actions" },
                "children": [{ "name": "label", "type": "text", "text": "Open" }, {
                  "name": "more", "type": "frame",
                  "children": [{
                    "name": "icon", "type": "frame",
                    "copy": { "component": "Icons / icon", "group": "Icons", "properties": { "name": "$icon" } }
                  }]
                }]
              }]
            }
            """
        val parameters: List<PenpotComponentParameter> =
            clickedButton.parameters +
                PenpotComponentParameter(
                    name = "onMoreClick",
                    type = "() -> Unit",
                    kind = PenpotComponentParameter.Kind.Click,
                    content = PenpotParameterContent.LayerClick("more"),
                    doc = "called on a click on `more`.",
                    hasDefault = false,
                )
        clicked(
                button("pencil"),
                button("bin"),
                buttonApi = clickedButton.copy(parameters = parameters),
            )
            .shouldBeEmpty()
    }

    @Test
    fun `the items of a list with other data are one callback 1`() {
        fun item(label: String): String =
            """
            {
              "name": "item", "type": "frame",
              "copy": { "component": "Actions / button", "group": "Actions" },
              "children": [{ "name": "label", "type": "text", "text": "$label" }]
            }
            """
        val list: PenpotComponentApi =
            button.copy(
                penpotName = "Lists / list",
                function = "SampleList",
                parameters =
                    listOf(
                            "items" to PenpotParameterContent.ListItems("items[]"),
                            "item" to PenpotParameterContent.ListItem("items[]"),
                        )
                        .map { (name, content) ->
                            PenpotComponentParameter(
                                name = name,
                                type =
                                    if (name == "items") "List<T>" else "@Composable (T) -> Unit",
                                kind = PenpotComponentParameter.Kind.Slot,
                                content = content,
                                doc = ScreenFixture.Doc,
                                hasDefault = false,
                            )
                        },
            )
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """
                        { "screens": [${screen(
                            "Home",
                            """
                            {
                              "name": "trips", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                              "copy": { "component": "Lists / list", "group": "Lists" },
                              "children": [{ "name": "items[]", "type": "frame", "children": [${item("Lisbon")}, ${item("Porto")}] }]
                            }
                            """,
                        ).joinToString()}], "components": {}, "images": {} }
                        """
                        ),
                    tokensJson = tokens,
                    apis = mapOf("Actions / button" to clickedButton, "Lists / list" to list),
                    packageName = "com.example.design",
                    themeName = "Sample",
                    stringResources = resources,
                )
                .generate()
        generated.messages.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").shouldContain("SampleList(")
    }
}
