package com.javiersc.penpot.gradle.plugin.internal.blueprint

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The format is written here and in Penpot Blueprint, and both check the same values, the ones of
 * https://github.com/JavierSegoviaCordoba/penpot-blueprint/blob/main/docs/format.cases.json
 */
internal class BlueprintFormatTest {

    private data class Case(val part: String, val value: JsonElement, val isWrong: Boolean)

    private val cases: List<Case> by lazy {
        val file = checkNotNull(this::class.java.getResource("/penpot/blueprint/format.cases.json"))
        (Json.parseToJsonElement(file.readText()) as JsonArray).map { case ->
            case as JsonObject
            Case(
                part = case.getValue("part").jsonPrimitive.content,
                value = case.getValue("value"),
                isWrong = (case["wrong"] as? JsonPrimitive)?.booleanOrNull == true,
            )
        }
    }

    private fun faultOf(case: Case): String? =
        try {
            val key: BlueprintKey = BlueprintKey.entries.first { it.key == case.part }
            BlueprintPartReader.read(key, BlueprintValue.parse(case.value.toString()))
            null
        } catch (exception: BlueprintValueException) {
            exception.message
        }

    @Test
    fun `it knows the same parts as Blueprint 1`() {
        BlueprintKey.entries
            .map { it.key }
            .shouldContainExactlyInAnyOrder(cases.map { it.part }.distinct())
    }

    @Test
    fun `it reads what Blueprint writes, and refuses what it refuses 1`() {
        cases
            .filter { (faultOf(it) != null) != it.isWrong }
            .map { "${it.part} ${it.value}: ${faultOf(it) ?: "is read"}" }
            .shouldBeEmpty()
    }
}
