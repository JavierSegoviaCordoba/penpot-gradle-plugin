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
    /** The design doesn't say something that it always has to, so the build fails without it. */
    val isLack: Boolean = false,
) {
    val text: String = "`$layer` of the Penpot file `$file`: $message"

    companion object {
        /** The first ones say it, and the reports have them all. */
        private const val Listed: Int = 20

        /** What the build says of the [lacks], or null without them. */
        fun lacking(lacks: List<BlueprintNote>): String? {
            if (lacks.isEmpty()) return null
            val texts: String =
                if (lacks.size == 1) "A text doesn't say what happens when it doesn't fit"
                else "${lacks.size} texts don't say what happens when they don't fit"
            val more: String =
                if (lacks.size <= Listed) ""
                else "\n  - and ${lacks.size - Listed} more, which `penpotAnalyze` lists"
            return "$texts, so nobody would know that something is cut: say it in Penpot Blueprint with `room`. `penpot-cli fix <file> --from " +
                "blueprint` writes what each one does today.\n" +
                lacks.take(Listed).joinToString("\n") {
                    "  - `${it.layer}` of the Penpot file `${it.file}`"
                } +
                more
        }
    }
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

    /** What [place] has to say, also in a build that isn't strict. */
    fun lack(place: BlueprintPlace, message: String): Unit =
        note(place, message, isFault = true, isLack = true)

    private fun note(
        place: BlueprintPlace,
        message: String,
        isFault: Boolean,
        isLack: Boolean = false,
    ) {
        // Nobody generates a draft
        if (!place.isGenerated) return
        noted += BlueprintNote(place.layer.file.name, place.path, message, isFault, isLack)
    }
}
