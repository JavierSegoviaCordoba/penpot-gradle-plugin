package com.javiersc.penpot.gradle.plugin

import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The JSON of a design where every layer, component or board that says [fact] says [others]. */
internal fun String.replacingFact(fact: PenpotFact, vararg others: PenpotFact): String =
    changingFacts {
        if (it == fact) others.toList() else listOf(it)
    }

/** The JSON of a design where every fact is the ones that [change] gives. */
internal fun String.changingFacts(change: (PenpotFact) -> List<PenpotFact>): String = changing {
    PenpotFacts(it.all.flatMap(change))
}

/** The JSON of a design where what only says [facts] says [others]. */
internal fun String.replacingFacts(facts: PenpotFacts, others: PenpotFacts): String = changing {
    if (it == facts) others else it
}

private fun String.changing(change: (PenpotFacts) -> PenpotFacts): String {
    fun changed(json: JsonElement): JsonElement =
        when (json) {
            is JsonObject ->
                JsonObject(
                    json.mapValues { (key, value) ->
                        if (key == PenpotFacts.Key) {
                            change(PenpotFacts.of(value)).json() ?: JsonArray(emptyList())
                        } else changed(value)
                    }
                )
            is JsonArray -> JsonArray(json.map(::changed))
            else -> json
        }
    return changed(Json.parseToJsonElement(this)).toString()
}
