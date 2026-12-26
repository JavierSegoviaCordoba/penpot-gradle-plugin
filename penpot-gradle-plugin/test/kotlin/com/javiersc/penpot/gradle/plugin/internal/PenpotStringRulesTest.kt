package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Which texts of the screens are strings, with the marks `@data`, `@string` and `@plural`. */
internal class PenpotStringRulesTest {

    private fun json(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

    private fun marks(marks: List<String>): String = marks.joinToString { "\"$it\"" }

    private fun text(
        name: String,
        vararg marks: String,
        mainMarks: List<String> = emptyList(),
    ): String =
        """{"name": "$name", "type": "text", "marks": [${marks(marks.toList())}],
            "mainMarks": [${marks(mainMarks)}]}"""

    private fun board(name: String, vararg layers: String, marks: List<String> = emptyList()) =
        """{"name": "$name", "type": "frame", "marks": [${marks(marks)}],
            "children": [${layers.joinToString()}]}"""

    /** A copy of `Cards / trip`, whose main has [annotation], with its name marked as [marks]. */
    private fun trip(
        vararg marks: String,
        annotation: String = "",
        texts: List<String> = listOf(text("title"), text("meta")),
    ): String =
        """{"name": "trip", "type": "frame", "marks": [${marks(marks.toList())}],
            "copy": {"component": "Cards / trip", "annotation": "$annotation"},
            "children": [${texts.joinToString()}]}"""

    /** The rules of the texts of a board of a screen with the [layers], by name. */
    private fun rules(
        vararg layers: String,
        problems: MutableList<String>? = null,
    ): Map<String, PenpotTextRule> {
        val rules =
            PenpotStringRules(
                mains =
                    mapOf(
                        "Cards / trip" to
                            listOf(json(trip()), json(trip(texts = listOf(text("badge")))))
                    ),
                customMarks = emptySet(),
            )
        val found: MutableList<String> = mutableListOf()
        val marked: JsonObject =
            rules.marked(json(board("Trips [wide]", *layers)), isMain = false, found::add)
        if (problems == null) found.shouldBeEmpty() else problems += found
        fun texts(layer: JsonObject): List<JsonObject> =
            if (layer.string("type") == "text") listOf(layer)
            else layer.objects("children").flatMap(::texts)
        return texts(marked).associate { it.string("name").orEmpty() to rules.rule(it) }
    }

    private fun problems(vararg layers: String): List<String> =
        mutableListOf<String>().also { rules(*layers, problems = it) }

    private fun PenpotTextRule?.of(
        text: String,
        role: PenpotTextRole = PenpotTextRole.Text,
    ): PenpotTextSource = shouldNotBeNull().source(text, role)

    // region without marks

    @Test
    fun `words are strings and values are data 1`() {
        val rule: PenpotTextRule? = rules(text("title"))["title"]
        listOf("Save", "Forgot password?", "¿Olvidaste la contraseña?", "A").forEach {
            rule.of(it).shouldBe(PenpotTextSource.Fixed)
        }
        listOf(
                "1,250.00 €",
                "18/11/2026",
                "—",
                "",
                "4 Jan",
                "Thursday, 1 January 2026",
                "Fri 10 Jul at 9 am",
                "November 2026",
                "Tue, 3rd of March – Sun 8",
                "jane@example.com",
                "https://example.com/trips/lisbon",
                "www.example.com",
            )
            .forEach { rule.of(it).shouldBe(PenpotTextSource.Data) }
    }

    @Test
    fun `words with a number or a quote are undecided 1`() {
        val rule: PenpotTextRule? = rules(text("title"))["title"]
        listOf(
                "Step 2 of 4",
                "Paid on 4 January",
                "Marcus 2",
                "Delete “Lisbon”?",
                "Delete \"Lisbon\"?",
                "Delete «Lisbon»?",
                "Delete „Lisbon“?",
            )
            .forEach { rule.of(it).shouldBe(PenpotTextSource.Undecided) }
        // An apostrophe isn't a quote
        rule.of("You can't undo it, it's gone").shouldBe(PenpotTextSource.Fixed)
    }

    @Test
    fun `the role of a text of a field says what it is 1`() {
        val rule: PenpotTextRule? = rules(text("value"))["value"]
        rule.of("Lisbon", PenpotTextRole.Field).shouldBe(PenpotTextSource.Data)
        rule.of("Search a trip", PenpotTextRole.Placeholder).shouldBe(PenpotTextSource.Fixed)
        // An example with words and a number is of the design, as nobody gives it
        rule.of("For example, ES00", PenpotTextRole.Placeholder).shouldBe(PenpotTextSource.Fixed)
        rule.of("0.00", PenpotTextRole.Placeholder).shouldBe(PenpotTextSource.Data)
        rule.of("Write a date", PenpotTextRole.Error).shouldBe(PenpotTextSource.Option)
    }

    @Test
    fun `the texts of a list are data 1`() {
        val rules: Map<String, PenpotTextRule> =
            rules(board("rows[]", board("row", text("title"))), text("heading"))
        rules["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        rules["title"]?.inList.shouldBe(true)
        rules["heading"].of("Trips").shouldBe(PenpotTextSource.Fixed)
    }

    // endregion

    // region marks

    @Test
    fun `the marks of a text correct it both ways 1`() {
        rules(text("title", "@data"))["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        val inList: Map<String, PenpotTextRule> =
            rules(board("rows[]", text("title", "@string"), text("meta")))
        inList["title"].of("Language").shouldBe(PenpotTextSource.Fixed)
        // The mark names the text, so its number doesn't matter
        inList["title"].of("Top 10 trips").shouldBe(PenpotTextSource.Fixed)
        inList["meta"].of("English").shouldBe(PenpotTextSource.Data)
        rules(text("status", "@data", "@string"))["status"]
            .of("Paid")
            .shouldBe(PenpotTextSource.Option)
    }

    @Test
    fun `the mark of a board is of its texts, but not of the values 1`() {
        val rules: Map<String, PenpotTextRule> =
            rules(board("rows[]", text("title"), text("total"), marks = listOf("@string")))
        rules["title"].of("Language").shouldBe(PenpotTextSource.Fixed)
        rules["total"].of("1,250.00 €").shouldBe(PenpotTextSource.Data)
        // Nor of the numbers inside a text, which would be part of the string
        rules["title"].of("Suppliers (3)").shouldBe(PenpotTextSource.Undecided)
        rules(trip(annotation = "@data\\n@string"))["title"]
            .of("2 to check")
            .shouldBe(PenpotTextSource.Undecided)
        rules(board("header", text("title"), marks = listOf("@data")))["title"]
            .of("Lisbon")
            .shouldBe(PenpotTextSource.Data)
    }

    @Test
    fun `the annotation of a main marks the texts of its copies 1`() {
        val all: Map<String, PenpotTextRule> = rules(trip(annotation = "A trip.\\n@data"))
        all["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        all["title"]?.markedMain.shouldBe("Cards / trip")
        val one: Map<String, PenpotTextRule> = rules(trip(annotation = "@data: title"))
        one["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        one["meta"].of("Leaves soon").shouldBe(PenpotTextSource.Fixed)
        one["meta"]?.isMarked.shouldBe(false)
        // A text that only another variant has is known too
        rules(trip(annotation = "@data: badge"))["title"]?.isMarked.shouldBe(false)
    }

    @Test
    fun `the nearest mark wins, first the ones of the screen 1`() {
        // The copy over its main
        rules(trip("@string", annotation = "@data"))["title"]
            .of("Your trips")
            .shouldBe(PenpotTextSource.Fixed)
        rules(trip("@string: title", annotation = "@data")).let {
            it["title"].of("Your trips").shouldBe(PenpotTextSource.Fixed)
            it["meta"].of("Two weeks").shouldBe(PenpotTextSource.Data)
        }
        // The name of a text over the copy, and a board over the main
        val renamed: String = trip("@string", texts = listOf(text("title", "@data"), text("meta")))
        rules(renamed)["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        rules(board("list", trip(annotation = "@data"), marks = listOf("@string")))["title"]
            .of("Your trips")
            .shouldBe(PenpotTextSource.Fixed)
        // The name of a text in its main over the annotation of the main
        val inMain: List<String> = listOf(text("title", mainMarks = listOf("@string")))
        rules(trip(annotation = "@data", texts = inMain))["title"]
            .of("Your trips")
            .shouldBe(PenpotTextSource.Fixed)
    }

    @Test
    fun `a mark gives a key or the data of a text 1`() {
        rules(text("title", "@string: payments.record"))["title"]?.key.shouldBe("payments_record")
        rules(trip("@string: title = trips.first"))["title"]?.key.shouldBe("trips_first")
        rules(trip("@string: title = {city} soon")).let {
            it["title"]?.form.shouldBe(PenpotStringForm(null, "{city} soon"))
            it["meta"]?.form.shouldBeNull()
        }
        rules(text("seats", "@plural: {count} seat | {count} seats"))["seats"]
            ?.form
            .shouldBe(PenpotStringForm("{count} seat", "{count} seats"))
    }

    @Test
    fun `a mark that isn't valid is a problem 1`() {
        problems(trip("@data: name"))
            .single()
            .shouldBe(
                "`trip` has `@data: name`, but it has no text with that name: its texts are `badge`, `meta`, `title`"
            )
        problems(trip("@string: trips.first"))
            .single()
            .shouldBe(
                "`trip` has `@string: trips.first`, but it has 2 texts: write which one, as `@string: meta = trips.first`"
            )
        problems(text("title", "@string: Payments record")).single().shouldContain("isn't a key")
        problems(text("title", "@string: {a}{b}")).single().shouldContain("isn't valid")
        problems(text("title", "@plural: a seat | many seats"))
            .single()
            .shouldContain("whose quantity isn't valid: name it, as `{count} seat | {count} seats`")
        problems(trip(annotation = "@data: name"))
            .single()
            .shouldContain("the annotation of `Cards / trip` has `@data: name`")
    }

    // endregion

    // region forms

    @Test
    fun `the data of a text comes from the design 1`() {
        val form: PenpotStringForm =
            PenpotStringForm.of("{taken} of {total} seats").shouldNotBeNull()
        form.values("12 of 48 seats").shouldBe(mapOf("taken" to "12", "total" to "48"))
        form.values("Full").shouldBeNull()
        form.formatted(numbers = setOf("taken", "total")).shouldBe(null to "%1\$d of %2\$d seats")
        form.formatted(numbers = setOf("total")).second.shouldBe("%1\$s of %2\$d seats")
        // The signs of the text aren't the ones of a regular expression
        PenpotStringForm.of("Paid (by {who})?")
            ?.values("Paid (by Jane)?")
            .shouldBe(mapOf("who" to "Jane"))
        // The same data twice is one
        PenpotStringForm.of("{city}, all of {city}")?.names.shouldBe(listOf("city"))
    }

    @Test
    fun `a plural reads its data from any of its texts 1`() {
        val form: PenpotStringForm =
            PenpotStringForm.ofPlural("One seat in {bus} | {count} seats in {bus}")
                .shouldNotBeNull()
        form.names.shouldContainExactly("count", "bus")
        form.quantity.shouldBe("count")
        form.values("3 seats in Blue").shouldBe(mapOf("count" to "3", "bus" to "Blue"))
        form.values("One seat in Blue").shouldBe(mapOf("count" to "1", "bus" to "Blue"))
        form.formatted(setOf("count")).shouldBe("One seat in %2\$s" to "%1\$d seats in %2\$s")
    }

    @Test
    fun `the data of a text needs a name and a text between 1`() {
        listOf("{} seats", "{1st} seat", "{a}{b}", "{a} {b}", "seats").forEach {
            PenpotStringForm.of(it).shouldBeNull()
        }
        listOf("{count} seats", "a | b", "{a} | {b} | {c}").forEach {
            PenpotStringForm.ofPlural(it).shouldBeNull()
        }
    }

    // endregion

    // region keys

    @Test
    fun `the key of a short text is its text 1`() {
        listOf(
                "Save" to "save",
                "Forgot password?" to "forgot_password",
                "+ Add" to "plus_add",
                "Terms & conditions" to "terms_and_conditions",
                "Don't save" to "dont_save",
                "Día de hoy" to "dia_de_hoy",
                // A keyword of Kotlin, and a name that starts with a number
                "Continue" to "text_continue",
                "2 seats" to "text_2_seats",
                "…" to "",
            )
            .forEach { (text, key) -> PenpotStringKeys.ofText(text).shouldBe(key) }
        PenpotStringKeys.isShared("Record a payment").shouldBeTrue()
        PenpotStringKeys.isShared("Record a payment now").shouldBeFalse()
    }

    @Test
    fun `the key of a long text is its place 1`() {
        PenpotStringKeys.ofNames(listOf("Payments - Record", "hint"))
            .shouldBe("payments_record_hint")
        PenpotStringKeys.ofNames(listOf("Share (overlay)", "copy-link", "supporting"))
            .shouldBe("share_overlay_copy_link_supporting")
        PenpotStringKeys.normalized("status.open-now").shouldBe("status_open_now")
    }

    // endregion
}
