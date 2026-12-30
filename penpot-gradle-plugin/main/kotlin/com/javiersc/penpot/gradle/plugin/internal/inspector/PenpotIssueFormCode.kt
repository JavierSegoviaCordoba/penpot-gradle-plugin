package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The form of an issue. */
internal object PenpotIssueFormCode {

    val Code: String =
        """
        |import androidx.compose.foundation.background
        |import androidx.compose.foundation.border
        |import androidx.compose.foundation.layout.Arrangement
        |import androidx.compose.foundation.layout.Box
        |import androidx.compose.foundation.layout.Column
        |import androidx.compose.foundation.layout.Row
        |import androidx.compose.foundation.layout.fillMaxSize
        |import androidx.compose.foundation.layout.fillMaxWidth
        |import androidx.compose.foundation.layout.padding
        |import androidx.compose.foundation.rememberScrollState
        |import androidx.compose.foundation.text.BasicText
        |import androidx.compose.foundation.text.BasicTextField
        |import androidx.compose.foundation.text.input.TextFieldLineLimits
        |import androidx.compose.foundation.text.input.TextFieldState
        |import androidx.compose.foundation.verticalScroll
        |import androidx.compose.runtime.Composable
        |import androidx.compose.runtime.LaunchedEffect
        |import androidx.compose.runtime.remember
        |import androidx.compose.ui.Alignment
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.focus.FocusRequester
        |import androidx.compose.ui.focus.focusRequester
        |import androidx.compose.ui.input.pointer.pointerInput
        |import androidx.compose.ui.platform.LocalDensity
        |import androidx.compose.ui.platform.LocalUriHandler
        |import androidx.compose.ui.platform.LocalWindowInfo
        |import androidx.compose.ui.platform.UriHandler
        |import androidx.compose.ui.semantics.contentDescription
        |import androidx.compose.ui.semantics.semantics
        |import androidx.compose.ui.unit.IntSize
        |import androidx.compose.ui.unit.dp
        |import kotlin.math.roundToInt
        |
        |/** The form of an [issue] over the whole window, which opens it in GitHub filled in. */
        |@Composable
        |internal fun PenpotIssueForm(issue: PenpotIssue, onClose: () -> Unit) {
        |    val repository: String = PenpotInspectorSettings.repository ?: return
        |    val browser: UriHandler = LocalUriHandler.current
        |    val pixels: IntSize = LocalWindowInfo.current.containerSize
        |    val density: Float = LocalDensity.current.density
        |    val window =
        |        IntSize((pixels.width / density).roundToInt(), (pixels.height / density).roundToInt())
        |    val url: String = issue.url(repository, PenpotInspectorSettings.template, window)
        |    val isTooLong: Boolean = url.length > PenpotIssue.MaxUrl
        |    val message: FocusRequester = remember { FocusRequester() }
        |    LaunchedEffect(issue) { message.requestFocus() }
        |    Box(
        |        modifier =
        |            Modifier.fillMaxSize()
        |                .background(PenpotInspectorStyle.Scrim)
        |                .pointerInput(Unit) {}
        |                .padding(PenpotInspectorStyle.Margin),
        |        contentAlignment = Alignment.Center,
        |    ) {
        |        PenpotInspectorCard(width = 470.dp) {
        |            BasicText("New issue", style = PenpotInspectorStyle.Title)
        |            Column(
        |                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        |                verticalArrangement = Arrangement.spacedBy(6.dp),
        |            ) {
        |                BasicText("TITLE", style = PenpotInspectorStyle.Label)
        |                PenpotIssueField("Title", issue.title)
        |                BasicText("WHAT IS WRONG?", style = PenpotInspectorStyle.Label)
        |                PenpotIssueField(
        |                    label = "What is wrong",
        |                    state = issue.message,
        |                    modifier = Modifier.focusRequester(message),
        |                    lines = 4,
        |                )
        |                BasicText("ADDED FOR YOU", style = PenpotInspectorStyle.Label)
        |                Column(
        |                    modifier = Modifier.penpotIssueBox(),
        |                    verticalArrangement = Arrangement.spacedBy(6.dp),
        |                ) {
        |                    issue.data(window).forEach {
        |                        BasicText(it.text, style = PenpotInspectorStyle.Body)
        |                    }
        |                }
        |            }
        |            if (isTooLong) {
        |                BasicText(
        |                    text = "It is too long for GitHub to open it: make it shorter",
        |                    style = PenpotInspectorStyle.Strong,
        |                )
        |            }
        |            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        |                PenpotInspectorButton(
        |                    text = "Open in GitHub",
        |                    onClick = {
        |                        browser.openUri(url)
        |                        onClose()
        |                    },
        |                    isMain = true,
        |                    isLink = true,
        |                    enabled = !isTooLong,
        |                )
        |                PenpotInspectorButton("Cancel", onClick = onClose)
        |            }
        |        }
        |    }
        |}
        |
        |@Composable
        |private fun PenpotIssueField(
        |    label: String,
        |    state: TextFieldState,
        |    modifier: Modifier = Modifier,
        |    lines: Int = 1,
        |) {
        |    BasicTextField(
        |        state = state,
        |        modifier = modifier.penpotIssueBox().semantics { contentDescription = label },
        |        lineLimits =
        |            if (lines == 1) TextFieldLineLimits.SingleLine
        |            else TextFieldLineLimits.MultiLine(minHeightInLines = lines),
        |        textStyle = PenpotInspectorStyle.Body,
        |    )
        |}
        |
        |private fun Modifier.penpotIssueBox(): Modifier =
        |    fillMaxWidth()
        |        .background(PenpotInspectorStyle.Field, PenpotInspectorStyle.ButtonShape)
        |        .border(1.dp, PenpotInspectorStyle.Line, PenpotInspectorStyle.ButtonShape)
        |        .padding(10.dp)
        |"""
            .trimMargin()
}
