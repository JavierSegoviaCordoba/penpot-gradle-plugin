package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentGenerator
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig
import com.javiersc.penpot.gradle.plugin.internal.PenpotGeneratedComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokens
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Component
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Layer
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.board
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.file
import com.javiersc.penpot.gradle.plugin.internal.parse
import com.javiersc.penpot.gradle.plugin.internal.parseDrawings
import com.javiersc.penpot.gradle.plugin.internal.rules.NotGeneratedDependencyRule
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotResultSubject
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** What each rule of the components says, whole, in a small design that breaks it. */
internal class PenpotComponentRulesTest {

    private val config: PenpotComponentsConfig = ClickedDesignFixture.Config

    private fun generated(
        vararg components: Component,
        config: PenpotComponentsConfig = this.config,
    ): PenpotGeneratedComponents {
        val library = file("Library", emptyList(), components.toList())
        val read: JsonObject = design("library" to library).files.getValue("library")
        val extracted: JsonObject = PenpotComponents.extract(read)
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(extracted),
                drawings = PenpotComponents.parseDrawings(extracted),
                tokens = PenpotTokens.parse(ClickedDesignFixture.Tokens),
                config = config,
            )
            .generate()
    }

    /** The faults of a design with the [components], as `Forms / tag: message`. */
    private fun faults(vararg components: Component): List<String> =
        generated(*components).violations.map { "${it.component}: ${it.message}" }

    private fun main(
        id: String,
        vararg layers: Layer,
        says: Map<String, String> = emptyMap(),
        more: String = Hugs,
    ): Layer = board(id, id, *layers, says = says, more = more)

    /** An icon whose drawing is the [path]. */
    private fun icon(id: String, path: String = "M0,0L24,24"): Layer {
        val drawing =
            Layer(
                "$id-path",
                "path",
                "path",
                emptyMap(),
                properties(
                    """{"x": 0, "y": 0, "width": 24, "height": 24, "content": "$path",
                    "strokes": [{"strokeColor": "#102030", "strokeOpacity": 1, "strokeWidth": 2}],
                    "appliedTokens": {"strokeColor": "color.ink"}}"""
                ),
                emptyList(),
            )
        return board(id, id, drawing, more = """{"x": 0, "y": 0, "width": 24, "height": 24}""")
    }

    private fun properties(json: String) = board("any", "any", more = json).properties

    // region names

    @Test
    fun `two components with one name that aren't variants 1`() {
        faults(Component(main("one"), "tag"), Component(main("two"), "tag"))
            .shouldContain(
                "Forms / tag: 2 components have this name: rename them, or make them variants of " +
                    "one component"
            )
    }

    @Test
    fun `two components with the same composable 1`() {
        faults(
                Component(main("one"), "tag", group = "New forms"),
                Component(main("two"), "tag", group = "Old forms"),
            )
            .shouldContainExactly(
                "New forms / tag: it is the composable `FormsTag`, as `Old forms / tag`: rename one",
                "Old forms / tag: it is the composable `FormsTag`, as `New forms / tag`: rename one",
            )
    }

    @Test
    fun `components with the same name take the one of their group, whatever it is 1`() {
        generated(
                Component(main("one"), "tag", group = "Native"),
                Component(main("two"), "tag", group = "Forms"),
            )
            .files
            .map { it.fileName }
            .shouldContainAll("NativeTag.kt", "FormsTag.kt")
    }

    @Test
    fun `a name that starts with a number says which one 1`() {
        faults(Component(main("one"), "2 columns"))
            .single { "starts with a number" in it }
            .shouldBe("Forms / 2 columns: `2Columns` starts with a number: rename it in Penpot")
    }

    @Test
    fun `an include and an exclude that match nothing 1`() {
        generated(
                Component(main("one"), "tag"),
                config = config.copy(includes = listOf("Forms", "Maps"), excludes = listOf("Old")),
            )
            .warnings
            .shouldContainExactly(
                "`include(\"Maps\")` matches no Penpot component",
                "`exclude(\"Old\")` matches no Penpot component",
            )
    }

    // endregion

    // region icons

    @Test
    fun `an icon without a letter in its name, and images that are read alike 1`() {
        faults(
                Component(icon("one"), "icon", group = "Icons", variant = "name=--"),
                Component(icon("two"), "city map", group = "Images"),
                Component(icon("three"), "cityMap", group = "Images"),
            )
            .shouldContainExactly(
                "Icons / icon (name=--): its name has no letters nor numbers: give it one with them",
                "Images / city map: it is `SampleTheme.image.cityMap`, as `Images / cityMap`: rename one",
                "Images / cityMap: it is `SampleTheme.image.cityMap`, as `Images / city map`: rename one",
            )
    }

    @Test
    fun `an image that is a group of others 1`() {
        faults(
                Component(icon("one"), "logo", group = "Images"),
                Component(icon("two"), "Logo", group = "Images", variant = "size=small"),
            )
            .shouldContainExactly(
                "Images / logo: it is `SampleTheme.image.logo`, which has other images inside: " +
                    "rename one"
            )
    }

    @Test
    fun `an icon with a drawing for each size 1`() {
        faults(
                Component(icon("one"), "home", group = "Icons", variant = "size=small"),
                Component(
                    icon("two", path = "M0,12L24,12"),
                    "home",
                    group = "Icons",
                    variant = "size=large",
                ),
            )
            .shouldContainExactly(
                "Icons / home: the variants `size=large` and `size=small` have different drawings, " +
                    "and an icon has one: give each one its name in the property `name`, or the same drawing"
            )
    }

    // endregion

    // region variants

    @Test
    fun `variants that lack a property or are drawn twice 1`() {
        faults(
                Component(main("one"), "tag", variant = "size=small, tone=calm"),
                Component(main("two"), "tag", variant = "size=small, tone=calm"),
                Component(main("three"), "tag", variant = "size=large"),
            )
            .shouldContainExactly(
                "Forms / tag: the variant `size=large` doesn't have the properties `size`, `tone`: " +
                    "add the ones it lacks",
                "Forms / tag: size=small, tone=calm is two variants: change a property of one, or " +
                    "delete it",
            )
    }

    @Test
    fun `a variant for what Compose does 1`() {
        faults(
                Component(main("one"), "tag", variant = "state=default"),
                Component(main("two"), "tag", variant = "state=pressed"),
            )
            .shouldContainExactly(
                "Forms / tag: the variant `state=pressed` is an interaction state: Compose handles " +
                    "pressed, hover and focus, remove it"
            )
    }

    @Test
    fun `a tab that is never selected 1`() {
        faults(
                Component(
                    main("one", says = mapOf("click" to """{"kind": "undecided", "as": "tab"}""")),
                    "tag",
                )
            )
            .shouldContainExactly(
                "Forms / tag: it is `click.as: tab`, which is selected or not, and nothing says " +
                    "which variant is the selected one: choose it in `variants.selected`, as " +
                    "`checked = yes`, or another value of `click`"
            )
    }

    @Test
    fun `what a component says of its variants is of the ones that it has 1`() {
        fun faults(variants: String): List<String> =
            faults(
                Component(
                    main("one", says = mapOf("variants" to variants)),
                    "tag",
                    variant = "checked=no",
                ),
                Component(
                    main("two", says = mapOf("variants" to variants)),
                    "tag",
                    variant = "checked=yes",
                ),
            )
        val valid = """{"selected": "checked = yes", "chosenByApp": ["checked"]}"""
        faults(valid).filter { "variants" in it }.shouldBe(emptyList())
        faults(
                """{"selected": "checked = on", "disabled": "state = off", "chosenByApp": ["tone"]}"""
            )
            .shouldContainAll(
                "Forms / tag: `variants.selected` is `checked = on`, and it has no variant with it: " +
                    "choose another one",
                "Forms / tag: `variants.disabled` is `state = off`, and it has no variant with it: " +
                    "choose another one",
                "Forms / tag: `variants.chosenByApp` has `tone`, and it has no property with that " +
                    "name: choose one of `checked`",
            )
    }

    @Test
    fun `a calendar with variants, and one that is clicked 1`() {
        val month: Map<String, String> = mapOf("calendar" to """{"view": "month"}""")
        faults(
                Component(main("one", says = month), "days", variant = "size=small"),
                Component(main("two", says = month), "days", variant = "size=large"),
            )
            .shouldContainExactly(
                "Forms / days: it is `calendar.view: month`, and it has 2 variants: draw one, as its " +
                    "days have the variants"
            )
        faults(
                Component(
                    main("one", says = month + ("click" to """{"kind": "undecided"}""")),
                    "days",
                )
            )
            .shouldContain(
                "Forms / days: it is `calendar.view: month` and `click.as: button`: keep `calendar.view: " +
                    "month`, as its days are clicked, not it"
            )
    }

    // endregion

    @Test
    fun `a code whose cells aren't generated 1`() {
        val subject =
            PenpotResultSubject(
                component = "Forms / code",
                functionName = "Code",
                uses = setOf("Forms / cell"),
                valid = setOf("Forms / code"),
                failed = emptySet(),
                namesakes = emptyList(),
            )
        NotGeneratedDependencyRule.check(subject)
            .map { it.message }
            .shouldContainExactly(
                "it draws `Forms / cell`, which is not generated: fix its violations, or include it"
            )
    }

    private companion object {
        const val Hugs: String =
            """{"layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "auto",
            "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 20}"""
    }
}
