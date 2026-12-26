package com.javiersc.penpot.gradle.plugin.internal

/**
 * Material slot → the token that fills it: the exceptions first, then the `material` tokens named
 * as the slot (`material.<prefix>.<slot>`), then the other tokens by name.
 */
internal fun PenpotComposeGenerator.slots(
    category: String,
    prefix: String,
    slots: List<String>,
    exceptions: Map<String, String>,
    reference: List<ThemeToken>,
    accepts: (ThemeToken) -> Boolean,
): Map<String, Slot> {
    val candidates: List<ThemeToken> = reference.filter(accepts)
    val result: MutableMap<String, Slot> = linkedMapOf()
    exceptions.forEach { (tokenName, slot) ->
        if (slot !in slots) {
            problem(
                "`$slot` is not a Material 3 $category slot; the slots are ${slots.joinToString()}"
            )
        }
        val token: ThemeToken? = candidates.firstOrNull { it.token.name == tokenName }
        if (token == null) {
            problem("The Penpot token `$tokenName` doesn't exist or is not a $category token")
        } else {
            result[slot] = Slot(token.group, token.property)
        }
    }
    val excepted: Set<String> = exceptions.keys
    slots
        .filterNot { it in result }
        .forEach { slot ->
            val exact: ThemeToken? = candidates.firstOrNull {
                it.token.name !in excepted &&
                    it.group == Material3Group &&
                    it.flatName == "$prefix${slot.replaceFirstChar(Char::uppercaseChar)}"
            }
            if (exact != null) result[slot] = Slot(exact.group, exact.property)
        }
    slots
        .filterNot { it in result }
        .forEach { slot ->
            val matches: List<ThemeToken> = candidates.filter {
                it.token.name !in excepted &&
                    it.group != Material3Group &&
                    it.flatName.expandSizes() == slot
            }
            when {
                matches.size == 1 -> result[slot] = Slot(matches[0].group, matches[0].property)
                matches.size > 1 ->
                    problem(
                        "The Penpot tokens ${matches.joinToString { "`${it.token.name}`" }} " +
                            "match the Material 3 $category `$slot`: choose one with an exception"
                    )
            }
        }
    val unmapped: List<String> = slots.filterNot { it in result }
    if (unmapped.isNotEmpty()) {
        warnings +=
            "No Penpot token for the Material 3 $category slots ${unmapped.joinToString()}, " +
                "which keep Material's defaults"
    }
    return slots.filter { it in result }.associateWith { result.getValue(it) }
}
