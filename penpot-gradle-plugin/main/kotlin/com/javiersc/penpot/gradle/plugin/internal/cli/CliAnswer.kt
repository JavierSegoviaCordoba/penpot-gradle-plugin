package com.javiersc.penpot.gradle.plugin.internal.cli

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * What `penpot-cli` prints with `--json`, as its `docs/json.md` says. No property has a default
 * value: a field or a `type` that changes fails here, and it is never taken for an empty one.
 */
@Serializable
internal data class CliAnswer<T>(val command: CliCommand, val outcome: T) {

    companion object {

        /** The `format` of the answers that these classes read. */
        const val Format: Int = 1

        // A new field is not a new format, so it is not a fault
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads the [text] that a command printed, whose outcome is one of [outcome]. */
        fun <T> read(text: String, outcome: KSerializer<T>): CliAnswer<T> {
            val format: Int =
                try {
                    json.decodeFromString(CliHeader.serializer(), text).format
                } catch (exception: SerializationException) {
                    throw CliFormatException(
                        "it is not an answer with the format $Format, as the ones of an old " +
                            "penpot-cli: use a newer one",
                        exception,
                    )
                }
            if (format != Format) {
                val newer: String = if (format > Format) "Penpot plugin" else "penpot-cli"
                throw CliFormatException(
                    "it has the format $format, and this plugin reads the $Format: use a newer " +
                        newer
                )
            }
            return try {
                json.decodeFromString(serializer(outcome), text)
            } catch (exception: SerializationException) {
                throw CliFormatException(exception.message.orEmpty(), exception)
            }
        }
    }
}

/** An answer of `penpot-cli` that isn't as this plugin knows it. */
internal class CliFormatException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** What is read first of an answer, as the rest depends on it. */
@Serializable private data class CliHeader(val format: Int)

/** The commands that the plugin asks for. */
@Serializable
internal sealed interface CliCommand {

    /** How it is written. */
    val word: String

    @Serializable
    @SerialName("fix")
    data object Fix : CliCommand {
        override val word: String = "fix"
    }

    @Serializable
    @SerialName("fixes")
    data object Fixes : CliCommand {
        override val word: String = "fixes"
    }

    @Serializable
    @SerialName("fonts")
    data object Fonts : CliCommand {
        override val word: String = "fonts"
    }

    @Serializable
    @SerialName("picture")
    data object Picture : CliCommand {
        override val word: String = "picture"
    }

    @Serializable
    @SerialName("undo")
    data object Undo : CliCommand {
        override val word: String = "undo"
    }

    @Serializable
    @SerialName("version")
    data object Version : CliCommand {
        override val word: String = "version"
    }
}

@Serializable
internal data class CliError(val message: String, val problems: List<String>) {

    /** The error with each one of its problems in a line. */
    val text: String
        get() = (listOf(message) + problems.map { "  - $it" }).joinToString("\n")
}

/** What a command that couldn't look at everything left out. */
@Serializable internal data class CliNotLooked(val file: CliFile, val why: String)

@Serializable internal data class CliFile(val id: String, val name: String)
