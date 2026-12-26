package com.javiersc.penpot.gradle.plugin.internal

/**
 * A folder of tokens of the design, as `color` or `color.month.april`, which is a class of the
 * theme: its tokens are properties, with their [Type], and its folders are properties with the
 * class of each one.
 *
 * If all the folders of a folder have the same tokens, as the months of `color.month`, they share
 * one class, `SampleColorMonthItem` for a theme named `Sample`.
 */
internal class PenpotTokenFolder<Type>
private constructor(
    /** The Kotlin names of the folders up to this one, as `color`, `month`, `april`. */
    val path: List<String>,
    val className: String,
    /** The type of each token, by its Kotlin name. */
    val tokens: Map<String, Type>,
    /** The folders inside it, by their Kotlin name. */
    val folders: Map<String, PenpotTokenFolder<Type>>,
    /** Its class is the one of all the folders next to it, which have the same tokens. */
    val isShared: Boolean,
) {

    /** `color.month.april`. */
    val name: String = path.joinToString(".")

    /** This folder and all the ones inside it, the ones inside first. */
    fun all(): List<PenpotTokenFolder<Type>> = folders.values.flatMap { it.all() } + this

    companion object {

        /** How the theme reads a token, as `color.month.april.frame`, from its Penpot name. */
        fun path(token: String): String = token.split(".").joinToString(".") { it.toCamelName() }

        /**
         * The folder [name] of the theme [theme], with the types of its [tokens] by the path inside
         * it, as `month.april.frame`.
         */
        fun <Type> of(
            theme: String,
            name: String,
            tokens: Map<String, Type>,
        ): PenpotTokenFolder<Type> =
            of(listOf(name.toCamelName()), "$theme${name.toPascalName()}", tokens, false)

        private fun <Type> of(
            path: List<String>,
            className: String,
            tokens: Map<String, Type>,
            isShared: Boolean,
        ): PenpotTokenFolder<Type> {
            val own: Map<String, Type> = tokens.filterKeys { "." !in it }.toSortedMap()
            val inside: Map<String, Map<String, Type>> =
                tokens.entries
                    .filter { "." in it.key }
                    .groupBy({ it.key.substringBefore(".") }) {
                        it.key.substringAfter(".") to it.value
                    }
                    .mapValues { (_, list) -> list.toMap() }
                    .toSortedMap()
            val same: String? = own.keys.firstOrNull { it in inside }
            if (same != null) {
                val token: String = (path + same).joinToString(".")
                penpotFail(
                    "The Penpot token `$token` and the folder `$token` have the same Kotlin name: " +
                        "rename one in Penpot, as `$token.default` for the token"
                )
            }
            val sharesClass: Boolean = inside.size > 1 && inside.values.distinct().size == 1
            return PenpotTokenFolder(
                path = path,
                className = className,
                tokens = own,
                folders =
                    inside.mapValues { (folder, list) ->
                        val suffix: String =
                            if (sharesClass) SharedClass
                            else folder.removeSurrounding("`").replaceFirstChar(Char::uppercaseChar)
                        of(path + folder, "$className$suffix", list, sharesClass)
                    },
                isShared = isShared,
            )
        }

        private const val SharedClass: String = "Item"
    }
}
