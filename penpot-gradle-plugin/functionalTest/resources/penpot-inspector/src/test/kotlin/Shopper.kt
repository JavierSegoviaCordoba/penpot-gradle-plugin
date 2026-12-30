package com.example.design

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown

/** A person that uses the shop of [test], and the pages that are [opened]. */
@OptIn(ExperimentalTestApi::class)
internal class Shopper(val test: ComposeUiTest) : UriHandler {
    val opened: MutableList<String> = mutableListOf()
    var hasDialog: Boolean by mutableStateOf(false)
    var clicks: Int = 0
    val text: TextFieldState = TextFieldState()

    override fun openUri(uri: String) {
        opened += uri
    }

    fun shows(vararg texts: String) {
        test.waitForIdle()
        texts.forEach { test.onAllNodesWithText(it).onFirst().assertIsDisplayed() }
    }

    fun hides(text: String) {
        test.waitForIdle()
        test.onNodeWithText(text).assertDoesNotExist()
    }

    /** The first one is the one of the component, or the only one. */
    fun press(text: String) {
        test.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()
        test.waitForIdle()
    }

    fun title(): String =
        test
            .onNodeWithContentDescription("Title")
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText]
            .text

    fun window(block: MouseInjectionScope.() -> Unit) {
        test.onAllNodes(isRoot()).onLast().performMouseInput(block)
        test.waitForIdle()
    }

    fun clickAt(position: Offset) {
        // In the layer over the others if it is as large as the window, or in the one of the app
        val roots: SemanticsNodeInteractionCollection = test.onAllNodes(isRoot())
        val last: SemanticsNodeInteraction = roots.onLast()
        val isWhole: Boolean = last.fetchSemanticsNode().size.width >= 1000
        (if (isWhole) last else roots.onFirst()).performMouseInput { click(position) }
        test.waitForIdle()
    }

    fun key(key: Key) {
        test.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        test.waitForIdle()
    }

    fun altI() {
        test.onAllNodes(isRoot()).onLast().performKeyInput {
            withKeyDown(Key.AltLeft) { pressKey(Key.I) }
        }
        test.waitForIdle()
    }
}


/** The shop with the inspector over it, for a person that does [use]. */
@OptIn(ExperimentalTestApi::class)
internal fun shop(use: Shopper.() -> Unit) {
    runDesktopComposeUiTest(1000, 700) {
        val shopper = Shopper(this)
        setContent {
            CompositionLocalProvider(LocalUriHandler provides shopper) {
                PenpotInspector {
                    Shop(
                        onClick = { shopper.clicks++ },
                        text = shopper.text,
                        hasDialog = shopper.hasDialog,
                    )
                }
            }
        }
        waitForIdle()
        shopper.use()
    }
}
