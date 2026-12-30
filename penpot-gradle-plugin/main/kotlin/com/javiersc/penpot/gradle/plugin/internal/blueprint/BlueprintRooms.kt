package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.FieldValue
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponents
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGroups
import java.util.Currency

/**
 * Checks that every text says what happens when it needs more room, with `room`, so none is cut
 * because nobody thought of it: another language, a larger amount or a larger font need it.
 */
internal class BlueprintRooms(
    private val reader: BlueprintReader,
    private val drawings: PenpotDrawingGroups,
    private val problems: BlueprintProblems,
) {
    /** The texts of the components whose copies draw an amount, once each. */
    private val cutAmounts: MutableSet<BlueprintLayer> = mutableSetOf()

    /** Checks the texts of [file], which are in its [places]. */
    fun check(file: BlueprintFile, places: List<BlueprintPlace>) {
        val fields: Set<String> = file.componentsWith<BlueprintField>()
        val drawnByHand: Set<String> = file.componentsWith<BlueprintCustom>()
        for (place: BlueprintPlace in places) {
            if (!place.isGenerated || !place.layer.isText || place.layer.words.isBlank()) continue
            val main: String? = place.main?.let(file::fullName)
            if (main in drawnByHand || main != null && isDrawing(main)) continue
            // What is written in a field scrolls in it
            val isWritten: Boolean =
                main in fields && place.layer.name.trim().lowercase() == FieldValue
            if (isWritten) continue
            val room: BlueprintRoom? = reader.see(place.layer).find<BlueprintRoom>()
            when {
                // A copy has the one of its component
                room == null -> if (place.kind == BlueprintPlace.Kind.Text) missing(place)
                room.cuts && isAmount(place.layer.words) -> cutAmount(place)
            }
        }
    }

    private fun missing(place: BlueprintPlace) {
        problems.lack(
            place,
            "it doesn't say what happens when it doesn't fit: say it in Penpot Blueprint with " +
                "`room`, as more lines, an ellipsis or smaller letters",
        )
    }

    private fun cutAmount(place: BlueprintPlace) {
        val source: BlueprintLayer = generateSequence(place.layer, reader::origin).last()
        if (!cutAmounts.add(source)) return
        val where: String =
            if (source === place.layer) "" else " in its component, `${source.name}`,"
        problems.fault(
            place,
            "it draws `${place.layer.words}`, and its `room` cuts it, so it would be another " +
                "amount: choose$where `shrink`, or `wrap` out of a component",
        )
    }

    private inline fun <reified T : BlueprintPart> BlueprintFile.componentsWith(): Set<String> =
        mains
            .filterKeys { id -> layers[id]?.let(reader::see)?.find<T>() != null }
            .values
            .map(::fullName)
            .toSet()

    private fun isDrawing(component: String): Boolean =
        drawings.of(component) in
            setOf(PenpotComponents.DefaultIconsGroup, PenpotComponents.DefaultImagesGroup)

    /** With more lines than one, an amount takes them before its ellipsis. */
    private val BlueprintRoom.cuts: Boolean
        get() =
            lines == 1 &&
                (tooLong == BlueprintRoom.TooLong.Ellipsis || tooLong == BlueprintRoom.TooLong.Icon)

    companion object {
        private val Word: Regex = Regex("\\p{L}+")

        /** Every currency by its code, as `EUR`. */
        private val Codes: Set<String> by lazy {
            Currency.getAvailableCurrencies().map(Currency::getCurrencyCode).toSet()
        }

        /**
         * If [words] are only an amount of money, as `1,234.50 €` or `1,234.50 EUR`, and not a
         * phrase with one.
         */
        fun isAmount(words: String): Boolean {
            val codes: Int = Word.findAll(words).count { it.value in Codes }
            val symbols: Int = words.count { it.category == CharCategory.CURRENCY_SYMBOL }
            val rest: String = Word.replace(words) { if (it.value in Codes) "" else it.value }
            return codes + symbols == 1 && rest.any(Char::isDigit) && rest.none(Char::isLetter)
        }
    }
}
