package com.example.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * A screen with a card, which has a button inside, a field out of the components, and a dialog if
 * it [hasDialog].
 */
@Composable
internal fun Shop(onClick: () -> Unit, text: TextFieldState, hasDialog: Boolean) {
    Box(
        Modifier.fillMaxSize()
            .penpotInspected(PenpotInspectedScreens.OrdersWide)
            .background(Color.White)
    ) {
        Column(
            Modifier.padding(20.dp)
                .size(400.dp, 300.dp)
                .penpotInspected(PenpotInspectedComponents.OrderCard)
                .background(Color.LightGray)
        ) {
            Box(
                Modifier.padding(start = 80.dp, top = 60.dp)
                    .size(100.dp, 40.dp)
                    .penpotInspected(PenpotInspectedComponents.PrimaryButton)
                    .background(Color.Cyan)
                    .clickable(onClick = onClick)
            ) {
                BasicText("Pay the order")
            }
        }
        BasicTextField(
            state = text,
            modifier = Modifier.offset(20.dp, 400.dp).size(200.dp, 40.dp).testTag("field"),
        )
        if (hasDialog) {
            Popup(properties = PopupProperties(focusable = true)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) { Pay() }
            }
        }
    }
}

@Composable
private fun Pay() {
    Box(
        Modifier.size(500.dp, 400.dp)
            .penpotInspected(PenpotInspectedScreens.PayWide)
            .background(Color.Yellow)
    ) {
        Box(
            Modifier.size(300.dp, 200.dp)
                .penpotInspected(PenpotInspectedComponents.DialogCard)
                .background(Color.Green)
        )
    }
}
