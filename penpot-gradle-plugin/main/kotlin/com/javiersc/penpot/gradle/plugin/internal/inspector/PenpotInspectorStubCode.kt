package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The call that an app draws itself in, in a build without the inspector. */
internal object PenpotInspectorStubCode {

    val Code: String =
        """
        |import androidx.compose.runtime.Composable
        |
        |/**
        | * The place of the inspector of the design, which is only in the builds that ask for it with
        | * `-Ppenpot.inspector=true`. This one doesn't have it, so it only draws [content].
        | */
        |@Composable
        |public fun PenpotInspector(content: @Composable () -> Unit) {
        |    content()
        |}
        |"""
            .trimMargin()
}
