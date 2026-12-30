package com.javiersc.penpot.gradle.plugin.internal.blueprint

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** Why a value that Penpot Blueprint saved can't be read. */
internal class BlueprintValueException(message: String) : RuntimeException(message)

/**
 * A value that Penpot Blueprint saved, at [path] in its key, as `pieces.0.name`. It is read as
 * strictly as Blueprint writes it: anything else is a [BlueprintValueException], never a guess.
 */
internal class BlueprintValue(private val json: JsonElement, private val path: String = "") {

    val isNull: Boolean
        get() = json is JsonNull

    val isText: Boolean
        get() = (json as? JsonPrimitive)?.isString == true

    fun fail(why: String): Nothing =
        throw BlueprintValueException(if (path.isEmpty()) "it $why" else "`$path` $why")

    fun string(): String =
        (json as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: fail("is $json, and it has to be a text")

    /** A text that isn't blank. */
    fun words(): String = string().ifBlank { fail("is empty") }

    /** The only value that a flag has. */
    fun yes(): Boolean =
        if ((json as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true) true
        else fail("is $json, and it can only be true: without it, it is false")

    fun count(): Int =
        (json as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it >= 1 }
            ?: fail("is $json, and it has to be a whole number from 1")

    /** The one of the [options] with this value. */
    fun <T> option(options: Iterable<T>, value: (T) -> String): T {
        val written: String = string()
        return options.firstOrNull { value(it) == written }
            ?: fail(
                "is `$written`, and it has to be ${options.joinToString(" or ") { "`${value(it)}`" }}"
            )
    }

    fun list(): List<BlueprintValue> =
        (json as? JsonArray)?.mapIndexed { index, item -> BlueprintValue(item, at("$index")) }
            ?: fail("is $json, and it has to be a list")

    /** A list with something. */
    fun some(): List<BlueprintValue> =
        list().ifEmpty { fail("has nothing: write one, or remove it") }

    /** The values by name, whichever they are. */
    fun map(): Map<String, BlueprintValue> =
        (json as? JsonObject)?.mapValues { (key, item) -> BlueprintValue(item, at(key)) }
            ?: fail("is $json, and it has to be an object")

    /** What [value] reads of each one of the [options] that there are, which have a [name]. */
    fun <K, V> mapOf(
        options: Iterable<K>,
        name: (K) -> String,
        value: (BlueprintValue) -> V,
    ): Map<K, V> =
        map().entries.associate { (key, item) ->
            val option: K =
                options.firstOrNull { name(it) == key }
                    ?: fail(
                        "has `$key`, and it can only have ${options.joinToString(" or ") { "`${name(it)}`" }}"
                    )
            option to value(item)
        }

    fun fields(): Fields = Fields(map())

    private fun at(key: String): String = if (path.isEmpty()) key else "$path.$key"

    /** The values of an object, which only has the ones that somebody asks for. */
    inner class Fields(private val values: Map<String, BlueprintValue>) {

        private val asked: MutableSet<String> = mutableSetOf()

        fun find(key: String): BlueprintValue? {
            asked += key
            return values[key]
        }

        fun get(key: String): BlueprintValue = find(key) ?: fail("has no `$key`")

        /** [value], once nothing is left that nobody asked for. */
        fun <T> only(value: T): T {
            val unknown: Set<String> = values.keys - asked
            if (unknown.isEmpty()) return value
            fail(
                "has ${unknown.joinToString(" and ") { "`$it`" }}, which this version of the plugin doesn't know"
            )
        }
    }

    companion object {

        fun parse(text: String): BlueprintValue =
            try {
                BlueprintValue(Json.parseToJsonElement(text))
            } catch (exception: SerializationException) {
                throw BlueprintValueException("it isn't JSON: `$text`")
            }
    }
}
