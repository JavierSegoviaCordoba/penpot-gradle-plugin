package com.example.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** The list of a field to choose from opens next to all of the field, not to what was clicked. */
@OptIn(ExperimentalTestApi::class)
class ChoiceTest {

    @Test
    fun `a click on its text, after another button`() = screen { opened ->
        onNodeWithTag("save").performMouseInput { click() }
        waitForIdle()
        assertEquals(bounds("save"), SampleClickAnchor.bounds)
        onNodeWithTag("text").performMouseInput { click() }
        waitForIdle()
        assertEquals(listOf("save", "list"), opened)
        assertEquals(bounds("field"), SampleClickAnchor.bounds)
    }

    @Test
    fun `a click on its box`() = screen { opened ->
        onNodeWithTag("save").performMouseInput { click() }
        onNodeWithTag("field").performMouseInput { click(topLeft) }
        waitForIdle()
        assertEquals(listOf("save", "list"), opened)
        assertEquals(bounds("field"), SampleClickAnchor.bounds)
    }

    @Test
    fun `a click on its arrow`() = screen { opened ->
        onNodeWithTag("arrow").performMouseInput { click() }
        waitForIdle()
        assertEquals(listOf("list"), opened)
        assertEquals(bounds("field"), SampleClickAnchor.bounds)
    }

    @Test
    fun `a key on its text`() = screen { opened ->
        onNodeWithTag("save").performMouseInput { click() }
        onNodeWithTag("text").requestFocus()
        onNodeWithTag("text").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(listOf("save", "list"), opened)
        assertEquals(bounds("field"), SampleClickAnchor.bounds)
    }

    private fun screen(test: ComposeUiTest.(opened: List<String>) -> Unit) = runComposeUiTest {
        val opened: MutableList<String> = mutableListOf()
        SampleClickAnchor.bounds = null
        setContent {
            Column {
                Button("save", Modifier.size(80.dp, 48.dp)) { opened += "save" }
                val open = { opened += "list" }
                Row(
                    Modifier.padding(start = 40.dp, top = 60.dp)
                        .size(300.dp, 56.dp)
                        .testTag("field")
                        .choiceArea(isText = false, enabled = true, onOpen = open)
                        .padding(8.dp)
                ) {
                    BasicTextField(
                        value = "Spain",
                        onValueChange = {},
                        readOnly = true,
                        modifier =
                            Modifier.size(200.dp, 40.dp)
                                .testTag("text")
                                .choiceArea(isText = true, enabled = true, onOpen = open),
                    )
                    Button("arrow", Modifier.size(48.dp, 40.dp), open)
                }
            }
        }
        test(opened)
    }

    @Composable
    private fun Button(name: String, modifier: Modifier, onClick: () -> Unit) {
        val source = remember { MutableInteractionSource() }
        Box(
            Modifier.testTag(name)
                .then(
                    sampleClick(
                        enabled = true,
                        kind = SampleClickKind.Layer,
                        content = Color.Black,
                    ) {
                        Modifier.clickable(source, indication = it, onClick = onClick)
                    }
                )
                .then(modifier)
        )
    }

    private fun ComposeUiTest.bounds(tag: String): Rect {
        val node: SemanticsNode = onNodeWithTag(tag).fetchSemanticsNode()
        return node.boundsInWindow
    }
}
