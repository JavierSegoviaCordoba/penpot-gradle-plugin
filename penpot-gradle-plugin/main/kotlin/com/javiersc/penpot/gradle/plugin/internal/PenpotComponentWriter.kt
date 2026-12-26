package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotComponentSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotDrawnComponentSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotVariantGroups
import com.javiersc.penpot.gradle.plugin.internal.rules.check

/** Writes the file of one component, or says why it can't. */
internal class PenpotComponentWriter(
    internal val generator: PenpotComponentGenerator,
    internal val component: PenpotComponent,
    internal val functionNames: Map<String, String>,
    /** How the generated components are called, by name, only for a calendar. */
    internal val calendarItems: Map<String, PenpotComponentApi>,
) {
    /** What the rules of its variants warn about. */
    var variantWarnings: List<String> = emptyList()

    internal val functionName: String = functionNames.getValue(component.name)

    /** The private composables of a component that is an official one in some theme. */
    internal val drawnName: String = "Drawn$functionName"
    internal val officialName: String = "Material3$functionName"

    val violations: MutableList<PenpotComponentViolation> = mutableListOf()
    internal val imports: MutableSet<String> = sortedSetOf()

    /** The private declarations that the composable uses, after it. */
    internal val helpers: MutableSet<String> = linkedSetOf()

    /** It draws an icon, or its caller does in a list, with the [iconFunction]. */
    internal var hasIcon: Boolean = false

    /** It has a click, whose effects are in the file of [PenpotClickEffects]. */
    internal var hasClick: Boolean = component.marks.calendar != null

    internal val propertyNames: List<String> =
        component.variants.flatMap { it.properties.keys }.distinct()

    internal val style: RootStyle = generator.rootStyle(component)

    /**
     * The fill of the root is translucent in some variant, or in a copy that overrides it: they all
     * draw the same `shadows` parameter.
     */
    internal val hasTranslucentRoot: Boolean by lazy {
        component.variants.any { generator.hasTranslucentFill(it.root) } ||
            generator.copiesByComponent[component.name]
                .orEmpty()
                .mapNotNull { it.overrides }
                .any(generator::hasTranslucentFill)
    }

    /**
     * What the layers with each name are in the variants, as `text` and `icon`: a name with several
     * ones needs a parameter for each.
     */
    internal val layerKinds: Map<String, Set<String>> by lazy {
        val kinds: MutableMap<String, MutableSet<String>> = mutableMapOf()
        fun collect(shape: PenpotShape) {
            val kind: String? =
                when {
                    shape.component == null -> "text".takeIf { shape.type == "text" }
                    shape.componentKind == PenpotComponentKind.Icon -> "icon"
                    shape.componentKind == PenpotComponentKind.Image -> "image"
                    else -> ContentKind
                }
            if (kind != null) kinds.getOrPut(shape.name.trim(), ::mutableSetOf) += kind
            if (shape.component == null && !shape.name.trim().endsWith(ListMark)) {
                shape.children.forEach(::collect)
            }
        }
        component.variants.forEach { variant -> variant.root.children.forEach(::collect) }
        kinds
    }

    /**
     * The names of several layers of a variant that are in different boards, as the `title` of a
     * header and the one of a footer: their parameters have the name of their board too, as
     * `headerTitle`.
     */
    internal val repeatedNames: Set<String> by lazy {
        component.variants
            .flatMap { variant ->
                val boards: MutableMap<String, MutableList<String>> = mutableMapOf()
                fun collect(board: PenpotShape) {
                    if (board.name.trim().endsWith(ListMark)) return
                    board.children.forEach { child ->
                        if (child.component != null || child.type == "text") {
                            boards.getOrPut(child.name.trim(), ::mutableListOf) +=
                                if (board === variant.root) "" else board.name.trim()
                        }
                        if (child.component == null) collect(child)
                    }
                }
                collect(variant.root)
                boards.filterValues { it.size > 1 && it.distinct().size == it.size }.keys
            }
            .toSet()
    }

    /** What the annotation of the component says, as `@clickable: button`. */
    internal val marks: PenpotMarks = component.marks

    /** Its variants that no caller chooses. */
    internal val drawnStates: PenpotDrawnStates = generator.states.getValue(component.name)

    /**
     * The field is a copy of another one, as the one of a password, which its caller draws with its
     * states.
     */
    internal val hasFieldCopy: Boolean =
        component.marks.textField == PenpotTextField.Password &&
            component.variants.none { variant ->
                fun has(shape: PenpotShape): Boolean =
                    (shape.type == "text" &&
                        shape.name.trim().lowercase() in setOf(FieldValue, FieldPlaceholder)) ||
                        shape.children.any(::has)
                has(variant.root)
            }

    /** The milliseconds of a change of the state of a field. */
    internal val stateDuration: String by lazy {
        marks.focusedDuration?.let { "${generator.theme}.${PenpotTokenFolder.path(it)}.toInt()" }
            ?: "${generator.themePrefix}ClickMotion.In".also { hasClick = true }
    }

    /** The components whose generated code this one uses. */
    internal val uses: MutableSet<String> = mutableSetOf()

    /** The property that says if a variant is selected, and its values that do. */
    internal val selectedValues: Pair<String, List<String>>? =
        propertyNames.firstNotNullOfOrNull { property ->
            val values: List<String> =
                component.variants.mapNotNull { it.properties[property] }.distinct()
            val on: List<String> = values.filter { it.trim().lowercase() in SelectedValues }
            if (on.isEmpty() || on.size == values.size) null else property to on
        }

    /**
     * The variants that are selected, as `state == SegmentState.Active`: the values `selected`,
     * `active`, `checked`, `on`, `true` or `yes` of a property that has other values.
     */
    internal val selected: String? = selectedValues?.let { (property, values) ->
        values.joinToString(" || ") {
            "${parameterName(property)} == ${enumName(property)}.${entryName(it)}"
        }
    }

    /** The values of [selectedValues] of a checkbox or a switch, if there is one of each. */
    internal fun toggle(): PenpotComponentToggle? {
        if (component.variants.none { it.marks.clickable?.isToggleable == true }) return null
        val (property: String, on: List<String>) = selectedValues ?: return null
        val off: List<String> =
            component.variants.mapNotNull { it.properties[property] }.distinct() - on.toSet()
        return PenpotComponentToggle(
            property = property,
            on = on.singleOrNull() ?: return null,
            off = off.singleOrNull() ?: return null,
        )
    }

    internal fun isSelected(variant: PenpotVariant): Boolean =
        selectedValues?.let { (property, values) -> variant.properties[property] in values }
            ?: false

    /** The variant property generated as a sealed interface, once the variants are built. */
    internal var sealed: SealedProperty? = null

    /**
     * The value of [sealed] whose code is being written, inside `with(purpose)`, where the `when`
     * only tells its variants apart; null for the code of every variant.
     */
    internal var scope: SealedValue? = null

    /** A `when` of the variants was written inside [scope]. */
    internal var scopeVaries: Boolean = false

    /**
     * The variants of [scope] whose one call is being written, as they share it and the others
     * don't; null for the code of all of them.
     */
    internal var group: List<PenpotVariant>? = null

    /** The variants whose code is being written, in the order of their values. */
    internal val scopeVariants: List<PenpotVariant>
        get() = group ?: scope?.variants ?: component.variants

    /** The variant properties that tell [scopeVariants] apart. */
    internal val scopeProperties: List<String>
        get() {
            val properties: List<String> = scope?.properties ?: propertyNames
            val variants: List<PenpotVariant> = group ?: return properties
            return properties.filter { property ->
                variants.map { it.properties[property] }.distinct().size > 1
            }
        }

    /** The enum of [property] where the code is being written. */
    internal fun enumOf(property: String): String =
        scope?.enums?.get(property) ?: enumName(property)

    /** Writes the code of the variants of [value] with [write]. */
    internal fun <T> inScope(value: SealedValue, write: () -> T): T {
        val previous: SealedValue? = scope
        scope = value
        try {
            return write()
        } finally {
            scope = previous
        }
    }

    /** Writes the only call of [variants] with [write]. */
    internal fun <T> inGroup(variants: List<PenpotVariant>, write: () -> T): T {
        group = variants
        try {
            return write()
        } finally {
            group = null
        }
    }

    /**
     * The selection of [variant], as `selected == CalendarDaySelected.Yes`, where its code is
     * written: inside the value of [sealed] that it has, if there is one.
     */
    internal fun selectedOf(variant: PenpotVariant): String? {
        val plan: SealedProperty = sealed ?: return selected
        val (property: String, on: List<String>) = selectedValues ?: return null
        val value: SealedValue = plan.valueAt(component.variants.indexOf(variant))
        if (property !in value.properties) return (variant.properties[property] in on).toString()
        val inside: List<String> =
            value.variants.mapNotNull { it.properties[property] }.distinct().filter { it in on }
        return inside
            .joinToString(" || ") {
                "${parameterName(property)} == ${value.enums.getValue(property)}.${entryName(it)}"
            }
            .ifEmpty { "false" }
    }

    internal fun enumName(property: String): String = "$functionName${property.toPascalName()}"

    internal fun parameterName(property: String): String = property.toCamelName()

    internal fun entryName(value: String): String = value.toPascalName()

    internal fun violation(
        rule: PenpotComponentRule,
        message: String,
        layer: List<String> = emptyList(),
    ) {
        violations += PenpotComponentViolation(component.name, rule, message, layer)
    }

    /** What the rules of the component read. */
    internal fun subject(): PenpotComponentSubject =
        PenpotComponentSubject(
            component = component,
            source = generator.sourcesByName.getValue(component.name),
            drawnStates = drawnStates,
            states = generator.states,
            functionName = functionName,
            hasFieldCopy = hasFieldCopy,
            componentsByName = generator.componentsByName,
            themes = generator.themes,
            tokensByName = generator.tokensByName,
            material3Group = generator.material3Group,
            linesOfCopies = generator.limitedTexts[component.name].orEmpty(),
            collapsedTexts = generator.collapsedTexts[component.name].orEmpty(),
            hasIconNextTo = { row, layer -> generator.collapsedNeighbor(row, layer) != null },
        )

    fun generate(): Generated? {
        violations += PenpotRules.components.check(subject())
        // The layers of a component with another violation are checked too, unless its variants
        // can't be told apart
        val isReadable: Boolean =
            component.variants.map { it.properties }.distinct().size == component.variants.size &&
                component.variants.all { it.properties.keys == propertyNames.toSet() }
        if (!isReadable) return null

        var builds: List<PenpotVariantWriter> =
            component.variants.map { variant ->
                PenpotVariantWriter(this, variant).apply { build() }
            }
        val problems: Map<Problem, List<PenpotVariantWriter>> =
            builds
                .flatMap { build -> build.problems.map { it to build } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, inVariants) -> inVariants.distinct() }
        problems.forEach { (problem, inVariants) ->
            val where: String =
                if (inVariants.size == builds.size || builds.size == 1) ""
                else inVariants.joinToString(prefix = " (", postfix = ")") { it.label }
            violation(problem.rule, "${problem.message}$where", problem.layer)
        }
        violations +=
            PenpotRules.drawnComponents.check(
                PenpotDrawnComponentSubject(subject(), builds.any { it.usesImageColor })
            )
        if (violations.isNotEmpty()) return null

        val photo: String? =
            builds.firstNotNullOfOrNull { it.imagePhoto?.takeIf { _ -> it.usesImageColor } }?.name
        sealed = sealedProperty(builds, photo)
        val groups: List<List<PenpotVariant>> =
            sealed?.values?.map { it.variants } ?: listOf(component.variants)
        variantWarnings = PenpotRules.variants.check(PenpotVariantGroups(component, groups))
        // The selection of a variant is written inside the value of the sealed property
        if (sealed != null && selectedValues != null) {
            builds =
                component.variants.map { variant ->
                    PenpotVariantWriter(this, variant).apply { build() }
                }
        }
        val merged: List<Param> =
            mergeParams(builds)?.map { param ->
                if (param.name != photo) param
                else
                    param.copy(
                        doc =
                            "${param.doc.removeSuffix(".")}; its most vivid color is the color " +
                                "of the shadows and glows of the component."
                    )
            } ?: return null
        val members: Map<SealedValue, List<Param>> = members(merged, builds)
        val params: List<Param> = topLevel(merged)
        val body: String =
            renderClickSources(builds) +
                renderFieldFocus(builds) +
                renderImageColor(builds) +
                renderFocusManager(builds) +
                renderStates(builds) +
                body(builds)
        val calendar: PenpotCalendarView? = marks.calendar
        if (calendar != null) return calendar(calendar, params, builds, body)
        val component: PenpotMaterial3Component? = marks.material
        val official: PenpotMaterial3Call? =
            if (component == null) null else official(component, builds, params) ?: return null
        return Generated(
            functionName = functionName,
            content = file(params, members, body, official),
            api = api(params, members, builds),
            uses = uses,
            hasIcon = hasIcon,
            hasClick = hasClick,
            official = component?.let { officialComponent(it, builds) },
        )
    }

    /** The variants of a problem, as ` (`state=active`)`, or nothing if it is in all. */
    internal fun List<PenpotVariantWriter>.where(builds: List<PenpotVariantWriter>): String =
        if (size == builds.size) "" else joinToString(prefix = " (", postfix = ")") { it.label }

    /** A layer that the caller fills, as a text, and not a style nor how it behaves. */
    internal val Param.isContent: Boolean
        get() =
            when (kind) {
                ParamKind.Value,
                ParamKind.Slot,
                ParamKind.OptionalLayer,
                ParamKind.OptionalSlot -> true
                ParamKind.Click -> name != "onClick"
                ParamKind.Style -> !isLayerStyle && style.params.none { it.name == name }
                ParamKind.Variant,
                ParamKind.Behavior -> false
            }

    /** The official component takes the style of a text, and not the corners of its layers. */
    internal fun PenpotMaterial3Call.uses(param: Param): Boolean =
        Regex("\\b${Regex.escape(param.name)}\\b").containsMatchIn(body)

    /** The style of a layer that a copy changes: see [styledLayers]. */
    internal val Param.isLayerStyle: Boolean
        get() = kind == ParamKind.Style && PenpotLayerStyle.ofDoc(doc) != null

    /** The style of a text whose color is an argument of the official component. */
    internal fun TextStyleCall.withoutColor(): String {
        val arguments: List<Arg> = call.arguments.filterNot { it.name == "color" }
        return if (arguments.isEmpty()) call.function.removeSuffix(".copy")
        else call.copy(arguments = arguments).inline()
    }

    /**
     * Each call of the body is in a function of its own, as the body is so long that the JVM can't
     * have it in one method: 64 KB.
     */
    internal var splits: Boolean = false

    /** The [call] of a branch at [indent], or in a function of its own: see [splits]. */
    internal fun StringBuilder.renderBranch(call: Call, indent: String) {
        if (!splits) {
            renderCall(call, indent = indent, isRoot = true, inline = true)
            return
        }
        appendLine("{")
        renderSplit(call, "$indent    ")
        appendLine("$indent}")
    }

    internal fun StringBuilder.renderSplit(call: Call, indent: String) {
        appendLine("$indent@Composable")
        appendLine("${indent}fun $SplitFunction() {")
        renderCall(call, indent = "$indent    ", isRoot = true)
        appendLine("$indent}")
        appendLine("$indent$SplitFunction()")
    }

    internal fun StringBuilder.renderCall(
        call: Call,
        indent: String,
        isRoot: Boolean = false,
        inline: Boolean = false,
    ) {
        if (!inline) append(indent)
        val chain: List<String> = call.modifiers.map { it.inline() }
        val base: String = if (isRoot) "modifier" else "Modifier"
        val modifier: List<String>? =
            when {
                chain.isEmpty() && isRoot -> listOf("modifier = modifier")
                chain.isEmpty() -> null
                chain.size == 1 -> "modifier = $base.${chain.single()}".lines()
                else ->
                    listOf("modifier =", "    $base") +
                        chain.flatMap { part -> ".$part".lines().map { "        $it" } }
            }
        val leading: List<Arg> =
            call.arguments.filter { it.name == null || it.name in LeadingArguments }
        val trailing: List<Arg> = call.arguments - leading.toSet()
        val count: Int = leading.size + trailing.size + if (modifier != null) 1 else 0
        val inlineArguments: String = (leading + trailing).joinToString { it.inline() }
        when {
            count == 0 -> {
                append(call.function)
                if (call.children == null) append("()")
            }
            modifier == null && inlineArguments.length <= InlineLength ->
                append("${call.function}($inlineArguments)")
            else -> {
                appendLine("${call.function}(")
                leading.forEach { appendLine("$indent    ${it.inline()},") }
                if (modifier != null) {
                    modifier.dropLast(1).forEach { appendLine("$indent    $it") }
                    appendLine("$indent    ${modifier.last()},")
                }
                trailing.forEach { appendLine("$indent    ${it.inline()},") }
                append("$indent)")
            }
        }
        val children: List<Call>? = call.children
        if (children != null) {
            val lambda: String =
                if (call.lambda.isEmpty()) "" else call.lambda.joinToString(postfix = " ->")
            appendLine(if (lambda.isEmpty()) " {" else " { $lambda")
            children.forEach { child -> renderCall(child, "$indent    ") }
            append("$indent}")
        }
        appendLine()
    }

    /** The sealed interface of [plan], with a class for each value that holds its [members]. */
    internal fun StringBuilder.sealedInterface(
        plan: SealedProperty,
        members: Map<SealedValue, List<Param>>,
    ) {
        appendLine("/**")
        appendLine(
            " * The `${plan.property}` variants of [$functionName], as Penpot names them, each " +
                "one with what only its variants have."
        )
        appendLine(" */")
        appendLine("public sealed interface ${plan.type} {")
        plan.values.forEach { sealedValue ->
            val fields: List<Param> = members.getValue(sealedValue)
            val name: String = entryName(sealedValue.value)
            val doc = "The `${plan.property}=${sealedValue.value}` variants."
            appendLine()
            if (fields.isEmpty()) {
                appendLine("    /** $doc */")
                appendLine("    public data object $name : ${plan.type}")
                return@forEach
            }
            appendLine("    /**")
            appendLine("     * $doc")
            appendLine("     *")
            fields.forEach {
                appendLine("     * @property ${it.name.removeSurrounding("`")} ${it.doc}")
            }
            appendLine("     */")
            appendLine("    public data class $name(")
            fields.forEach { field ->
                val default: String = field.default?.let { " = $it" }.orEmpty()
                appendLine("        public val ${field.name}: ${field.type}$default,")
            }
            appendLine("    ) : ${plan.type}")
        }
        appendLine("}")
        appendLine()
    }
}
