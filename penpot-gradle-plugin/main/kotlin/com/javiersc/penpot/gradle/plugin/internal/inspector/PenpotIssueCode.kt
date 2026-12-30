package com.javiersc.penpot.gradle.plugin.internal.inspector

/** An issue of GitHub about a component or a screen, and the address that starts it. */
internal object PenpotIssueCode {

    val Code: String =
        """
        |import androidx.compose.foundation.text.input.TextFieldState
        |import androidx.compose.runtime.Stable
        |import androidx.compose.ui.unit.IntSize
        |
        |/** An issue of GitHub about a [component], or about a [screen] alone, that a person writes. */
        |@Stable
        |internal class PenpotIssue(
        |    private val component: PenpotInspectedComponent?,
        |    private val screen: PenpotInspectedScreen?,
        |) {
        |    val title: TextFieldState =
        |        TextFieldState(listOfNotNull(component?.name, screen?.name).joinToString(" in ") + ": ")
        |
        |    /** What is wrong. */
        |    val message: TextFieldState = TextFieldState()
        |
        |    /** What the issue says without anybody writing it, with the size of the [window] in dp. */
        |    fun data(window: IntSize): List<PenpotIssueData> =
        |        listOfNotNull(
        |            component?.let {
        |                PenpotIssueData(
        |                    label = "Component",
        |                    value = it.name,
        |                    links = it.links,
        |                )
        |            },
        |            screen?.let {
        |                PenpotIssueData(
        |                    label = "Screen",
        |                    value = "${'$'}{it.name} (${'$'}{it.width})",
        |                    links = it.links,
        |                )
        |            },
        |            PenpotIssueData("Window", "${'$'}{window.width} × ${'$'}{window.height}"),
        |        )
        |
        |    /** The page of GitHub that creates it in [repository], as `john-doe/shop`, filled in. */
        |    fun url(repository: String, template: String?, window: IntSize): String {
        |        val data: String = data(window).joinToString("\n") { "- ${'$'}{it.markdown}" }
        |        val body: String = message.text.trim().toString() + "\n\n---\n" + data
        |        val query: List<Pair<String, String>> =
        |            listOfNotNull(
        |                template?.let { "template" to it },
        |                "title" to title.text.trim().toString(),
        |                "body" to body,
        |            )
        |        return "https://github.com/${'$'}repository/issues/new?" +
        |            query.joinToString("&") { (name, value) -> "${'$'}name=${'$'}{value.percentEncoded()}" }
        |    }
        |
        |    companion object {
        |        /** GitHub answers with an error to a longer address. */
        |        const val MaxUrl: Int = 8000
        |    }
        |}
        |
        |/** A line of the data of an issue, with its [links], each one a name and an address. */
        |internal data class PenpotIssueData(
        |    val label: String,
        |    val value: String,
        |    val links: List<Pair<String, String>> = emptyList(),
        |) {
        |    /** As the form shows it, only with the names of the links. */
        |    val text: String
        |        get() = "${'$'}label: " + (listOf(value) + links.map { it.first }).joinToString(" · ")
        |
        |    /** As the issue has it. */
        |    val markdown: String
        |        get() =
        |            "${'$'}label: " +
        |                (listOf(value) + links.map { (name, url) -> "[${'$'}name](${'$'}url)" }).joinToString(" · ")
        |}
        |
        |/** This text in the query of an address: all is escaped, but what never needs it. */
        |private fun String.percentEncoded(): String = buildString {
        |    for (byte in this@percentEncoded.encodeToByteArray()) {
        |        val char: Char = byte.toInt().toChar()
        |        if (byte > 0 && (char.isLetterOrDigit() || char in "-._~")) append(char)
        |        else append('%').append(byte.toUByte().toString(16).uppercase().padStart(2, '0'))
        |    }
        |}
        |"""
            .trimMargin()
}
