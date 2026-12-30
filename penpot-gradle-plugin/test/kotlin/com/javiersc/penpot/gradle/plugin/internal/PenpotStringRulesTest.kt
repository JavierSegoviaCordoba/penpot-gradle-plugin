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

/** Which texts of the screens are strings, and which ones are data. */
internal class PenpotStringRulesTest {

    private fun json(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

    private fun text(
        name: String,
        says: PenpotFact? = null,
        mainSays: PenpotFact? = null,
    ): String =
        """{"name": "$name", "type": "text", ${says(*listOfNotNull(says).toTypedArray())},
            ${mainSays(*listOfNotNull(mainSays).toTypedArray())}}"""

    private fun board(name: String, vararg layers: String): String =
        """{"name": "$name", "type": "frame",
            "children": [${layers.joinToString()}]}"""

    /** A copy of `Cards / trip` with the [texts]. */
    private fun trip(vararg texts: String): String =
        """{"name": "trip", "type": "frame", "copy": {"component": "Cards / trip"},
            "children": [${texts.joinToString()}]}"""

    /** The rules of the texts of a board of a screen with the [layers], by name. */
    private fun rules(
        vararg layers: String,
        problems: MutableList<String>? = null,
    ): Map<String, PenpotTextRule> {
        val rules = PenpotStringRules()
        val found: MutableList<String> = mutableListOf()
        val ruled: JsonObject = rules.ruled(json(board("Trips [wide]", *layers)), found::add)
        if (problems == null) found.shouldBeEmpty() else problems += found
        fun texts(layer: JsonObject): List<JsonObject> =
            if (layer.string("type") == "text") listOf(layer)
            else layer.objects("children").flatMap(::texts)
        return texts(ruled).associate { it.string("name").orEmpty() to rules.rule(it) }
    }

    private fun problems(vararg layers: String): List<String> =
        mutableListOf<String>().also { rules(*layers, problems = it) }

    private fun PenpotTextRule?.of(
        text: String,
        role: PenpotTextRole = PenpotTextRole.Text,
    ): PenpotTextSource = shouldNotBeNull().source(text, role)

    // region what nobody has said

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

    // region what is said

    @Test
    fun `what is said of a text corrects it both ways 1`() {
        rules(text("title", TextFacts.Data))["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        val inList: Map<String, PenpotTextRule> =
            rules(board("rows[]", text("title", TextFacts.Fixed), text("meta")))
        inList["title"].of("Language").shouldBe(PenpotTextSource.Fixed)
        // It is said of that text, so its number doesn't matter
        inList["title"].of("Top 10 trips").shouldBe(PenpotTextSource.Fixed)
        inList["meta"].of("English").shouldBe(PenpotTextSource.Data)
        rules(text("status", TextFacts.Chosen))["status"]
            .of("Paid")
            .shouldBe(PenpotTextSource.Option)
    }

    @Test
    fun `what a main says of a text is also of its copies 1`() {
        val all: Map<String, PenpotTextRule> =
            rules(trip(text("title", mainSays = TextFacts.Data), text("meta")))
        all["title"].of("Lisbon").shouldBe(PenpotTextSource.Data)
        all["title"]?.sayingMain.shouldBe("Cards / trip")
        all["meta"].of("Leaves soon").shouldBe(PenpotTextSource.Fixed)
        all["meta"]?.isSaid.shouldBe(false)
    }

    @Test
    fun `what a copy says goes before what its main says 1`() {
        val title: PenpotTextRule? =
            rules(trip(text("title", TextFacts.Fixed, mainSays = TextFacts.Data)))["title"]
        title.of("Your trips").shouldBe(PenpotTextSource.Fixed)
        title?.sayingMain.shouldBeNull()
    }

    @Test
    fun `a text has its key or its data 1`() {
        rules(text("title", TextFacts.key("payments_record")))["title"]
            ?.key
            .shouldBe("payments_record")
        rules(text("title", TextFacts.form("{city} soon")))["title"]
            ?.form
            .shouldBe(PenpotStringForm(null, "{city} soon"))
        rules(text("seats", TextFacts.form("{count} seats", one = "{count} seat")))["seats"]
            ?.form
            .shouldBe(PenpotStringForm("{count} seat", "{count} seats"))
    }

    @Test
    fun `data that isn't valid is a problem 1`() {
        problems(text("title", TextFacts.form("{a}{b}"))).single().shouldContain("isn't valid")
        problems(text("title", TextFacts.form("many seats", one = "a seat")))
            .single()
            .shouldContain("whose quantity isn't valid: name it, as `{count} seat | {count} seats`")
    }

    // endregion

    // region forms

    @Test
    fun `the data of a text comes from the design 1`() {
        val form: PenpotStringForm =
            PenpotStringForm(
                one = null,
                "{taken} of {total} seats",
                numbers = listOf("taken", "total"),
            )
        form.values("12 of 48 seats").shouldBe(mapOf("taken" to "12", "total" to "48"))
        form.values("Full").shouldBeNull()
        form.formatted().shouldBe(null to "%1\$d of %2\$d seats")
        form.copy(numbers = listOf("total")).formatted().second.shouldBe("%1\$s of %2\$d seats")
        // The signs of the text aren't the ones of a regular expression
        PenpotStringForm(one = null, "Paid (by {who})?")
            .values("Paid (by Jane)?")
            .shouldBe(mapOf("who" to "Jane"))
        // The same data twice is one
        PenpotStringForm(one = null, "{city}, all of {city}").names.shouldBe(listOf("city"))
    }

    @Test
    fun `a plural reads its data from any of its texts 1`() {
        val form: PenpotStringForm =
            PenpotStringForm(
                one = "One seat in {bus}",
                other = "{count} seats in {bus}",
                numbers = listOf("count"),
            )
        form.names.shouldContainExactly("count", "bus")
        form.quantity.shouldBe("count")
        form.values("3 seats in Blue").shouldBe(mapOf("count" to "3", "bus" to "Blue"))
        form.values("One seat in Blue").shouldBe(mapOf("count" to "1", "bus" to "Blue"))
        form.formatted().shouldBe("One seat in %2\$s" to "%1\$d seats in %2\$s")
    }

    @Test
    fun `the data of a text needs a name and a text between 1`() {
        listOf("{} seats", "{1st} seat", "{a}{b}", "{a} {b}", "seats").forEach {
            PenpotStringForm(one = null, it).isValid.shouldBe(false)
        }
        PenpotStringForm(one = "a", other = "b").isValid.shouldBe(false)
        PenpotStringForm(one = null, "{count} seats").isValid.shouldBe(true)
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
