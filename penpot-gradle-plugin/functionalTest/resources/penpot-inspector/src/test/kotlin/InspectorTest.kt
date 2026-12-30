package com.example.design

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals

/** The inspector over a small shop, used as a person does. */
@OptIn(ExperimentalTestApi::class)
class InspectorTest {

    @Test
    fun `the menu says the screen without a click on any component`() = shop {
        shows("Alt+I")
        press("Alt+I")

        shows("Orders", "wide · 2 components", "Inspect component", "Create issue")
        press("Penpot")
        assertEquals(listOf("https://penpot.example.com/orders"), opened)

        press("Close")
        hides("wide · 2 components")
    }

    @Test
    fun `the app is used while the menu is open`() = shop {
        press("Alt+I")
        clickAt(ButtonCenter)
        assertEquals(1, clicks)
    }

    @Test
    fun `the keys open and close it`() = shop {
        altI()
        shows("Inspect component")
        altI()
        hides("Inspect component")

        altI()
        key(Key.Escape)
        hides("Inspect component")
    }

    @Test
    fun `a field of the app keeps its keys`() = shop {
        test.onNodeWithTag("field").performClick()
        test.onNodeWithTag("field").performTextInput("a")
        test.onNodeWithTag("field").performKeyInput { pressKey(Key.I) }
        hides("Inspect component")
        test.onNodeWithTag("field").performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.I) } }
        shows("Inspect component")
        test.onNodeWithTag("field").performKeyInput { pressKey(Key.Escape) }
        hides("Inspect component")
        assertEquals("a", text.text.toString())
    }

    @Test
    fun `a click while inspecting chooses the smallest component and the app doesn't have it`() =
        shop {
            press("Alt+I")
            press("Inspect component")
            window { moveTo(ButtonCenter) }
            shows("PrimaryButton")

            clickAt(ButtonCenter)
            shows("Buttons", "Orders", "wide · 2 components")
            assertEquals(0, clicks)
            press("Storybook")
            assertEquals(listOf("http://localhost:6006/?path=/story/primary--story"), opened)

            clickAt(CardCorner)
            shows("OrderCard", "Cards")
            hides("Buttons")

            key(Key.Escape)
            clickAt(ButtonCenter)
            assertEquals(1, clicks)
        }

    @Test
    fun `an issue is filled in`() = shop {
        press("Alt+I")
        press("Inspect component")
        clickAt(ButtonCenter)
        press("Create issue")
        shows(
            "Component: PrimaryButton · Penpot · Storybook",
            "Screen: Orders (wide) · Penpot",
            "Window: 1000 × 700",
        )
        test.onNodeWithContentDescription("What is wrong").performTextInput("Cut & <small> ñ")
        press("Open in GitHub")

        val (page: String, query: String) = opened.single().split("?", limit = 2)
        assertEquals("https://github.com/john-doe/shop/issues/new", page)
        assertEquals(
            mapOf(
                "template" to "design.md",
                "title" to "PrimaryButton in Orders:",
                "body" to
                    """
                    Cut & <small> ñ

                    ---
                    - Component: PrimaryButton · [Penpot](https://penpot.example.com/primarybutton) · [Storybook](http://localhost:6006/?path=/story/primary--story)
                    - Screen: Orders (wide) · [Penpot](https://penpot.example.com/orders)
                    - Window: 1000 × 700
                    """
                        .trimIndent(),
            ),
            query.split("&").associate {
                val (name: String, value: String) = it.split("=")
                name to URLDecoder.decode(value, "UTF-8")
            },
        )
        hides("New issue")
    }

    @Test
    fun `escape closes the issue first`() = shop {
        press("Alt+I")
        press("Create issue")
        shows("New issue")
        assertEquals("Orders: ", title())
        test.onNodeWithContentDescription("What is wrong").performKeyInput { pressKey(Key.Escape) }
        hides("New issue")
        shows("Inspect component")
    }

    @Test
    fun `an issue too long for GitHub isn't opened`() = shop {
        press("Alt+I")
        press("Create issue")
        test.onNodeWithContentDescription("What is wrong").performTextInput("a".repeat(9000))
        press("Open in GitHub")
        assertEquals(emptyList(), opened)
        shows("New issue")
    }

    @Test
    fun `a dialog is the screen while it is open and what it covers isn't chosen`() = shop {
        press("Alt+I")
        hasDialog = true
        shows("Pay", "wide · 1 component")

        press("Inspect component")
        clickAt(ButtonCenter)
        shows("DialogCard")
        hides("PrimaryButton")

        press("Exit")
        hasDialog = false
        press("Alt+I")
        shows("Orders", "wide · 2 components")
    }

    @Test
    fun `without the inspector the pieces only draw themselves`() =
        runDesktopComposeUiTest(1000, 700) {
            setContent { Shop(onClick = {}, text = TextFieldState(), hasDialog = false) }
            onNodeWithText("Pay the order").assertIsDisplayed()
        }

    private companion object {
        val ButtonCenter: Offset = Offset(150f, 100f)
        val CardCorner: Offset = Offset(25f, 25f)
    }
}
