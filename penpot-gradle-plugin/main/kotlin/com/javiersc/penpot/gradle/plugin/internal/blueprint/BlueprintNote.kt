package com.javiersc.penpot.gradle.plugin.internal.blueprint

/** Something that Penpot Blueprint says and the generated code doesn't do. */
internal data class BlueprintNote(
    /** The name of its Penpot file. */
    val file: String,
    /** The layer, with the ones around it, as `Trips [wide] > card > title`. */
    val layer: String,
    val message: String,
    /** The design has to change. If not, the code is right but it doesn't have all that it says. */
    val isFault: Boolean,
) {
    val text: String = "`$layer` of the Penpot file `$file`: $message"
}

/** What is wrong in what Penpot Blueprint says of a design. */
internal class BlueprintProblems {

    private val written: MutableSet<String> = linkedSetOf()

    private val noted: MutableSet<BlueprintNote> = linkedSetOf()

    /** The data that can't be read. */
    val errors: List<String>
        get() = written.toList()

    val notes: List<BlueprintNote>
        get() = noted.toList()

    /** The [key] of [owner] can't be read because of [why]. */
    fun unreadable(owner: String, key: String, why: String?) {
        written += "Penpot Blueprint: `$key` of $owner can't be read: $why"
    }

    /** A mark with `@` that is still in the design, as the [message] says. */
    fun oldMark(message: String) {
        written += message
    }

    fun fault(place: BlueprintPlace, message: String): Unit = note(place, message, isFault = true)

    fun warning(place: BlueprintPlace, message: String): Unit =
        note(place, message, isFault = false)

    private fun note(place: BlueprintPlace, message: String, isFault: Boolean) {
        // Nobody generates a draft
        if (!place.isGenerated) return
        noted += BlueprintNote(place.layer.file.name, place.path, message, isFault)
    }
}
