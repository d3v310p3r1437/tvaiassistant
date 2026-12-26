package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DPadFocusBorder

/**
 * Custom Compose Modifier tailored for Android TV D-Pad focus navigation.
 * Scales element up slightly when focused, applies glowing neon border, and handles DPAD_CENTER/Enter keys.
 */
@Composable
fun Modifier.tvFocusable(
    onClick: () -> Unit,
    shape: Shape = RoundedCornerShape(16.dp),
    focusBorderColor: Color = DPadFocusBorder,
    borderWidth: Dp = 2.5.dp,
    scaleFactor: Float = 1.04f,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() }
): Modifier {
    val isFocused by interactionSource.collectIsFocusedAsState()
    val animatedScale by animateFloatAsState(
        targetValue = if (isFocused) scaleFactor else 1.0f,
        animationSpec = tween(durationMillis = 180),
        label = "tvFocusScale"
    )

    return this
        .scale(animatedScale)
        .shadow(
            elevation = if (isFocused) 16.dp else 4.dp,
            shape = shape,
            ambientColor = if (isFocused) focusBorderColor else Color.Black,
            spotColor = if (isFocused) focusBorderColor else Color.Black
        )
        .then(
            if (isFocused) {
                Modifier.border(borderWidth, focusBorderColor, shape)
            } else {
                Modifier
            }
        )
        .focusable(interactionSource = interactionSource)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
        .onKeyEvent { event ->
            if (event.type == KeyEventType.KeyUp && (
                event.key == Key.DirectionCenter ||
                event.key == Key.Enter ||
                event.key == Key.NumPadEnter
            )) {
                onClick()
                true
            } else {
                false
            }
        }
}
