package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The menu of the inspector and the card of a component. */
internal object PenpotInspectorCardCode {

    val Code: String =
        """
        |import androidx.compose.foundation.background
        |import androidx.compose.foundation.interaction.MutableInteractionSource
        |import androidx.compose.foundation.layout.Arrangement
        |import androidx.compose.foundation.layout.Box
        |import androidx.compose.foundation.layout.Column
        |import androidx.compose.foundation.layout.ColumnScope
        |import androidx.compose.foundation.layout.Row
        |import androidx.compose.foundation.layout.fillMaxWidth
        |import androidx.compose.foundation.layout.height
        |import androidx.compose.foundation.layout.padding
        |import androidx.compose.foundation.layout.width
        |import androidx.compose.foundation.shape.CircleShape
        |import androidx.compose.foundation.shape.RoundedCornerShape
        |import androidx.compose.foundation.text.BasicText
        |import androidx.compose.runtime.Composable
        |import androidx.compose.runtime.remember
        |import androidx.compose.ui.Alignment
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.input.pointer.pointerInput
        |import androidx.compose.ui.platform.LocalDensity
        |import androidx.compose.ui.platform.LocalUriHandler
        |import androidx.compose.ui.platform.LocalWindowInfo
        |import androidx.compose.ui.platform.UriHandler
        |import androidx.compose.ui.text.font.FontWeight
        |import androidx.compose.ui.unit.Dp
        |import androidx.compose.ui.unit.dp
        |
        |/** The floating button, which is always there. */
        |@Composable
        |internal fun PenpotInspectorToggle(inspector: PenpotInspectorState, modifier: Modifier = Modifier) {
        |    val source: MutableInteractionSource = remember { MutableInteractionSource() }
        |    Row(
        |        modifier =
        |            modifier
        |                .penpotInspectorStripes(CircleShape)
        |                .penpotInspectorClick(source, onClick = inspector::toggle)
        |                .padding(horizontal = 18.dp, vertical = 11.dp),
        |        horizontalArrangement = Arrangement.spacedBy(8.dp),
        |        verticalAlignment = Alignment.CenterVertically,
        |    ) {
        |        BasicText(
        |            text = "DEV",
        |            modifier =
        |                Modifier.background(PenpotInspectorStyle.Accent, RoundedCornerShape(4.dp))
        |                    .padding(horizontal = 6.dp, vertical = 2.dp),
        |            style =
        |                PenpotInspectorStyle.Label.copy(
        |                    color = PenpotInspectorStyle.OnAccent,
        |                    fontWeight = FontWeight.Bold,
        |                ),
        |        )
        |        val text: String =
        |            when (inspector.mode) {
        |                PenpotInspectorMode.Closed -> "Alt+I"
        |                PenpotInspectorMode.Menu -> "Close"
        |                PenpotInspectorMode.Inspecting -> "Exit"
        |            }
        |        if (inspector.mode != PenpotInspectorMode.Closed) PenpotInspectorIcon { drawCross() }
        |        BasicText(text, style = PenpotInspectorStyle.Strong)
        |    }
        |}
        |
        |/** A card of the inspector, up to [width] wide, whose clicks don't go to what is under it. */
        |@Composable
        |internal fun PenpotInspectorCard(
        |    modifier: Modifier = Modifier,
        |    width: Dp = 330.dp,
        |    content: @Composable ColumnScope.() -> Unit,
        |) {
        |    val window: Dp =
        |        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
        |    Column(
        |        modifier =
        |            modifier
        |                .width(minOf(width, window - PenpotInspectorStyle.Margin * 2))
        |                .penpotInspectorStripes(PenpotInspectorStyle.CardShape)
        |                .pointerInput(Unit) {}
        |                .padding(14.dp),
        |        verticalArrangement = Arrangement.spacedBy(8.dp),
        |        content = content,
        |    )
        |}
        |
        |/** The chosen component, if there is one, the screen, and what can be done with them. */
        |@Composable
        |internal fun PenpotInspectorMenu(inspector: PenpotInspectorState, modifier: Modifier = Modifier) {
        |    val component: PenpotInspectedComponent? = inspector.chosen?.piece as? PenpotInspectedComponent
        |    val screen: PenpotInspectedNode? = inspector.pieces.screen
        |    val board: PenpotInspectedScreen? = screen?.piece as? PenpotInspectedScreen
        |    PenpotInspectorCard(modifier = modifier) {
        |        if (component != null) {
        |            PenpotInspectorSection(
        |                label = "Component",
        |                name = component.name,
        |                detail = component.group,
        |                links = component.links,
        |            )
        |            PenpotInspectorLine()
        |        }
        |        if (screen != null && board != null) {
        |            val count: Int = inspector.pieces.componentsOf(screen)
        |            val components: String = if (count == 1) "1 component" else "${'$'}count components"
        |            PenpotInspectorSection(
        |                label = "Screen",
        |                name = board.name,
        |                detail = "${'$'}{board.width} · ${'$'}components",
        |                links = board.links,
        |            )
        |        } else {
        |            BasicText("No screen of the design is open", style = PenpotInspectorStyle.Body)
        |        }
        |        val isInspecting: Boolean = inspector.mode == PenpotInspectorMode.Inspecting
        |        val hasIssues: Boolean = PenpotInspectorSettings.repository != null
        |        if (isInspecting && !hasIssues) return@PenpotInspectorCard
        |        PenpotInspectorLine()
        |        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        |            if (!isInspecting) {
        |                PenpotInspectorButton("Inspect component", inspector::inspect, isMain = true)
        |            }
        |            if (hasIssues) {
        |                PenpotInspectorButton("Create issue", inspector::writeIssue, isMain = isInspecting)
        |            }
        |        }
        |    }
        |}
        |
        |/** A piece of the design, with its [links]: each one a name and an address. */
        |@Composable
        |private fun PenpotInspectorSection(
        |    label: String,
        |    name: String,
        |    detail: String,
        |    links: List<Pair<String, String>>,
        |) {
        |    val browser: UriHandler = LocalUriHandler.current
        |    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        |        BasicText(label.uppercase(), style = PenpotInspectorStyle.Label)
        |        BasicText(name, style = PenpotInspectorStyle.Title)
        |        if (detail.isNotEmpty()) BasicText(detail, style = PenpotInspectorStyle.Body)
        |    }
        |    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        |        links.forEach { (link, url) ->
        |            PenpotInspectorButton(link, onClick = { browser.openUri(url) }, isLink = true)
        |        }
        |    }
        |}
        |
        |@Composable
        |private fun PenpotInspectorLine() {
        |    Box(Modifier.fillMaxWidth().height(1.dp).background(PenpotInspectorStyle.Line))
        |}
        |"""
            .trimMargin()
}
