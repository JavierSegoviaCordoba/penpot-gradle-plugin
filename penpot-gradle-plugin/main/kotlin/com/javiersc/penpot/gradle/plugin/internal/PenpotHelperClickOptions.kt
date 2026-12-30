package com.javiersc.penpot.gradle.plugin.internal

/** A parameter of a Compose modifier or composable that the generated one also takes. */
internal class ComposeOption(
    val name: String,
    val type: String,
    val default: String,
    val content: PenpotParameterContent,
    val doc: String,
)

/** The parameters of `combinedClickable`, but its role and its indication. */
internal val ClickOptions: List<ComposeOption> =
    listOf(
        ComposeOption(
            name = "onClickLabel",
            type = "String?",
            default = "null",
            content = PenpotParameterContent.Other,
            doc = "what a click does, for accessibility.",
        ),
        ComposeOption(
            name = "onLongClickLabel",
            type = "String?",
            default = "null",
            content = PenpotParameterContent.Other,
            doc = "what a long click does, for accessibility.",
        ),
        ComposeOption(
            name = "onLongClick",
            type = "(() -> Unit)?",
            default = "null",
            content = PenpotParameterContent.Callback,
            doc = "called on a long click.",
        ),
        ComposeOption(
            name = "onDoubleClick",
            type = "(() -> Unit)?",
            default = "null",
            content = PenpotParameterContent.Callback,
            doc = "called on a double click.",
        ),
        ComposeOption(
            name = "hapticFeedbackEnabled",
            type = "Boolean",
            default = "true",
            content = PenpotParameterContent.Other,
            doc = "if a long click vibrates.",
        ),
    )
