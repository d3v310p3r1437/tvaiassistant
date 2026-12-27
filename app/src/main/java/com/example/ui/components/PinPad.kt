package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.family.ContentPolicy
import com.example.ui.PinPrompt
import com.example.ui.theme.DangerRed
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TvSurface

/** Number pad for the remote's arrow keys: digits never show, only dots. */
@Composable
fun PinPad(title: String, error: String?, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var entered by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TvSurface)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(if (entered.isEmpty()) "—" else "●".repeat(entered.length), color = Color.White, style = MaterialTheme.typography.headlineSmall)
        error?.let { Text(it, color = DangerRed) }
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { key ->
                    Box(modifier = Modifier.width(72.dp)) {
                        Chip(key, selected = key == "OK", onClick = {
                            when (key) {
                                "⌫" -> entered = entered.dropLast(1)
                                "OK" -> {
                                    onSubmit(entered)
                                    entered = ""
                                }
                                else -> if (entered.length < 6) entered += key
                            }
                        })
                    }
                }
            }
        }
        Chip("Болих", selected = false, onClick = onCancel)
    }
}

/** Full-screen PIN question for a step only a parent may take. */
@Composable
fun PinPromptOverlay(prompt: PinPrompt, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE6070B12)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Эцэг эхийн PIN хэрэгтэй", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            PinPad(title = prompt.title, error = prompt.error, onSubmit = onSubmit, onCancel = onCancel)
        }
    }
}

/** Shown in the child profile once today's time is used up. */
@Composable
fun TimeUpOverlay(onAddMinutes: (Int) -> Unit, onSwitchToAdult: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2070B12)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(ContentPolicy.TIME_UP, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("ТВ-ийн дууг хаалаа. Маргааш дахин үзэж болно.", color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip("+15 минут", selected = false, onClick = { onAddMinutes(15) })
                Chip("+30 минут", selected = false, onClick = { onAddMinutes(30) })
                Chip("Том хүний профайл", selected = false, onClick = onSwitchToAdult)
            }
        }
    }
}
