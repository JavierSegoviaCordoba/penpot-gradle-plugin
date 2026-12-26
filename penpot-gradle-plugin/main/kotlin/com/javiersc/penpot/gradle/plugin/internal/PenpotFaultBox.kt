package com.javiersc.penpot.gradle.plugin.internal

/**
 * The box that the generated code draws in the place of a part of the design with a fault: the rest
 * is drawn, the check of the design says what to change in Penpot, and a release refuses it.
 */
internal object PenpotFaultBox {

    /** The file of the box, the composable [function], of [packageName]. */
    fun file(function: String, packageName: String, visibility: String): String =
        """
        |// Generated from Penpot. Do not edit it.
        |
        |package $packageName
        |
        |import androidx.compose.foundation.clickable
        |import androidx.compose.foundation.layout.Arrangement
        |import androidx.compose.foundation.layout.Column
        |import androidx.compose.foundation.layout.defaultMinSize
        |import androidx.compose.foundation.layout.padding
        |import androidx.compose.foundation.text.BasicText
        |import androidx.compose.runtime.Composable
        |import androidx.compose.ui.Alignment
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.draw.drawBehind
        |import androidx.compose.ui.graphics.Color
        |import androidx.compose.ui.graphics.PathEffect
        |import androidx.compose.ui.graphics.drawscope.Stroke
        |import androidx.compose.ui.text.TextStyle
        |import androidx.compose.ui.text.style.TextAlign
        |import androidx.compose.ui.text.style.TextDecoration
        |import androidx.compose.ui.text.style.TextOverflow
        |import androidx.compose.ui.unit.dp
        |import androidx.compose.ui.unit.sp
        |
        |/**
        | * Takes the place of a part of the design that has a fault in Penpot, which
        | * `penpotCheck` tells how to mend.
        | *
        | * @param name the name of the layer or of the component with the fault.
        | * @param modifier the modifier of the box.
        | * @param links the clicks of what it takes the place of, by the name of their screen.
        | */
        |@Composable
        |$visibility fun $function(
        |    name: String,
        |    modifier: Modifier = Modifier,
        |    links: List<Pair<String, () -> Unit>> = emptyList(),
        |) {
        |    Column(
        |        verticalArrangement = Arrangement.Center,
        |        horizontalAlignment = Alignment.CenterHorizontally,
        |        modifier =
        |            modifier
        |                .drawBehind {
        |                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        |                    drawRect(FaultColor, style = Stroke(1.dp.toPx(), pathEffect = dash))
        |                }
        |                .defaultMinSize(minWidth = 8.dp, minHeight = 8.dp),
        |    ) {
        |        BasicText(name, style = FaultText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        |        for ((screen, onClick) in links) {
        |            BasicText(
        |                text = screen,
        |                style = FaultText.copy(textDecoration = TextDecoration.Underline),
        |                modifier = Modifier.clickable(onClick = onClick).padding(4.dp),
        |            )
        |        }
        |    }
        |}
        |
        |private val FaultColor: Color = Color(0xFF808080)
        |
        |private val FaultText: TextStyle =
        |    TextStyle(color = FaultColor, fontSize = 12.sp, textAlign = TextAlign.Center)
        |"""
            .trimMargin()
}
