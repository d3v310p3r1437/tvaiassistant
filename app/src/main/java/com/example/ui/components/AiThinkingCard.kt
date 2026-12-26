package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AiThinkingResponse
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ThinkingGold
import com.example.ui.theme.TvSurfaceElevated

@Composable
fun AiThinkingCard(
    response: AiThinkingResponse,
    modifier: Modifier = Modifier
) {
    var isThinkingExpanded by remember { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(TvSurfaceElevated.copy(alpha = 0.85f))
            .border(
                width = 1.5.dp,
                brush = Brush.horizontalGradient(
                    if (response.isThinkingActive) {
                        listOf(ThinkingGold, ElectricViolet)
                    } else {
                        listOf(NeonCyan, ElectricViolet)
                    }
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(20.dp)
    ) {
        // Top Header: User Prompt + Model Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (response.isThinkingActive) ThinkingGold.copy(alpha = 0.2f)
                            else NeonCyan.copy(alpha = 0.2f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (response.isThinkingActive) Icons.Default.Psychology else Icons.Default.AutoAwesome,
                        contentDescription = "AI Model",
                        tint = if (response.isThinkingActive) ThinkingGold else NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = response.rawPrompt,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (response.isThinkingActive) "${response.modelUsed} • Гүнзгий бодолт" else "${response.modelUsed} • Шуурхай горим",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (response.isThinkingActive) ThinkingGold else NeonCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // One line per action, green when it really happened, red when the TV could not do it.
        response.outcomes.forEach { outcome ->
            val tint = if (outcome.succeeded) LiveGreen else Color(0xFFF87171)
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = tint.copy(alpha = 0.15f),
                border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (outcome.succeeded) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                        contentDescription = if (outcome.succeeded) "Хийгдсэн" else "Хийгдээгүй",
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = outcome.message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tint
                    )
                }
            }
        }

        // Thinking Process Box (If High Thinking was invoked)
        if (response.thinkingProcess.isNotBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0F1523))
                    .border(1.dp, ThinkingGold.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(onClick = { isThinkingExpanded = !isThinkingExpanded }, shape = RoundedCornerShape(8.dp)),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = "Thinking",
                            tint = ThinkingGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${response.modelUsed}: бодолтын хураангуй",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ThinkingGold
                        )
                    }
                    Icon(
                        imageVector = if (isThinkingExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Toggle",
                        tint = ThinkingGold
                    )
                }

                AnimatedVisibility(
                    visible = isThinkingExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Text(
                        text = response.thinkingProcess,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 20.sp,
                        color = Color(0xFFE2E8F0),
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        }

        // Final answer, without repeating the action lines shown above.
        val answerText = response.outcomes
            .fold(response.finalAnswer) { acc, outcome -> acc.replace(outcome.message, "") }
            .trim()
        if (answerText.isNotBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = answerText,
                style = MaterialTheme.typography.bodyLarge,
                lineHeight = 24.sp,
                color = Color.White
            )
        }
    }
}
