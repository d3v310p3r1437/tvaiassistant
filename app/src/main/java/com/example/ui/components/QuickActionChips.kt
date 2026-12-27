package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.QuickVoiceCommand
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ThinkingGold
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSurfaceElevated

/**
 * Full dedicated screen for Quick Actions (under TvNavTab.QUICK_ACTIONS)
 */
@Composable
fun QuickActionChips(
    commands: List<QuickVoiceCommand>,
    onCommandClicked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf("Бүгд") }
    val categories = listOf("Бүгд", "Медиа", "Цаг агаар", "ТВ удирдлага", "Бодож хариулах")

    val filteredCommands = remember(selectedCategory, commands) {
        if (selectedCategory == "Бүгд") commands
        else {
            commands.filter { cmd ->
                when (selectedCategory) {
                    "Медиа" -> cmd.iconName in listOf("music", "movie")
                    "Цаг агаар" -> cmd.iconName == "cloud"
                    "ТВ удирдлага" -> cmd.iconName in listOf("tv", "volume_up", "volume_off", "bedtime")
                    "Бодож хариулах" -> cmd.isHighThinking || cmd.iconName == "psychology"
                    else -> true
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("quick_actions_full_screen")
    ) {
        Text(
            text = "Бэлэн тушаалууд",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
        Text(
            text = "Пультаар сонгоод OK дарна уу, эсвэл микрофонд хэлнэ үү.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
        )

        // Filter Category Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val isSelected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isSelected) NeonCyan.copy(alpha = 0.2f) else TvSurface)
                        .border(
                            1.dp,
                            if (isSelected) NeonCyan else Color(0xFF1E293B),
                            RoundedCornerShape(20.dp)
                        )
                        .tvFocusable(onClick = { selectedCategory = cat }, shape = RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = cat,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) NeonCyan else Color(0xFF94A3B8)
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 220.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(filteredCommands) { cmd ->
                QuickActionCard(
                    command = cmd,
                    onClick = { onCommandClicked(cmd.commandText) }
                )
            }
        }
    }
}

/**
 * 2-Row prompt suggestions display for main Assistant Dashboard
 * Completely visible in 2 rows without horizontal scrolling
 */
@Composable
fun QuickPromptCarousel(
    commands: List<QuickVoiceCommand>,
    onCommandClicked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val half = remember(commands) { (commands.size + 1) / 2 }
    val row1Commands = remember(commands, half) { commands.take(half) }
    val row2Commands = remember(commands, half) { commands.drop(half) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("quick_prompt_two_rows_section")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Шуурхай санал болгох тушаалууд",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(NeonCyan.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "2 мөр • 8 тушаал",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonCyan,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        // Row 1 (Fully visible, distributed equally)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            row1Commands.forEach { cmd ->
                QuickPromptGridTile(
                    command = cmd,
                    onClick = { onCommandClicked(cmd.commandText) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Row 2 (Fully visible, distributed equally)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            row2Commands.forEach { cmd ->
                QuickPromptGridTile(
                    command = cmd,
                    onClick = { onCommandClicked(cmd.commandText) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun QuickPromptGridTile(
    command: QuickVoiceCommand,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (command.iconName) {
        "music" -> Icons.Default.MusicNote
        "cloud" -> Icons.Default.Cloud
        "tv" -> Icons.Default.Tv
        "volume_up" -> Icons.AutoMirrored.Filled.VolumeUp
        "volume_off" -> Icons.AutoMirrored.Filled.VolumeMute
        "psychology" -> Icons.Default.Psychology
        "movie" -> Icons.Default.Movie
        else -> Icons.Default.Bolt
    }

    val accent = if (command.isHighThinking) ThinkingGold else NeonCyan
    val shortTitle = when (command.id) {
        "1" -> "Монгол дуу"
        "2" -> "Цаг агаар"
        "3" -> "Дуу 30%"
        "4" -> "Чимээгүй"
        "5" -> "Унтах цаг"
        "6" -> "YouTube"
        "7" -> "Бодож хариулах"
        "8" -> "Кино санал"
        else -> command.title
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF131D31),
                        Color(0xFF0F172A)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = if (command.isHighThinking) ThinkingGold.copy(alpha = 0.45f) else Color(0xFF1E293B),
                shape = RoundedCornerShape(14.dp)
            )
            .tvFocusable(
                onClick = onClick,
                shape = RoundedCornerShape(14.dp),
                focusBorderColor = accent
            )
            .padding(horizontal = 4.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = command.title,
                tint = accent,
                modifier = Modifier.size(17.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = shortTitle,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = categoryLabel(command.category),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (command.isHighThinking) ThinkingGold else Color(0xFF64748B),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun CompactPromptChip(
    command: QuickVoiceCommand,
    onClick: () -> Unit
) {
    val icon = when (command.iconName) {
        "music" -> Icons.Default.MusicNote
        "cloud" -> Icons.Default.Cloud
        "tv" -> Icons.Default.Tv
        "volume_up" -> Icons.AutoMirrored.Filled.VolumeUp
        "volume_off" -> Icons.AutoMirrored.Filled.VolumeMute
        "psychology" -> Icons.Default.Psychology
        "movie" -> Icons.Default.Movie
        else -> Icons.Default.AutoAwesome
    }

    val accent = if (command.isHighThinking) ThinkingGold else NeonCyan

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xFF0F172A),
                        Color(0xFF1E293B)
                    )
                )
            )
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .tvFocusable(
                onClick = onClick,
                shape = RoundedCornerShape(16.dp),
                focusBorderColor = accent
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = command.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "\"${command.commandText}\"",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun QuickActionCard(
    command: QuickVoiceCommand,
    onClick: () -> Unit
) {
    val icon = when (command.iconName) {
        "music" -> Icons.Default.MusicNote
        "cloud" -> Icons.Default.Cloud
        "tv" -> Icons.Default.Tv
        "volume_up" -> Icons.AutoMirrored.Filled.VolumeUp
        "volume_off" -> Icons.AutoMirrored.Filled.VolumeMute
        "psychology" -> Icons.Default.Psychology
        "movie" -> Icons.Default.Movie
        else -> Icons.Default.Bolt
    }

    val iconColor = if (command.isHighThinking) ThinkingGold else NeonCyan
    val borderColor = if (command.isHighThinking) ThinkingGold.copy(alpha = 0.45f) else Color(0xFF1E293B)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(TvSurface)
            .border(1.5.dp, borderColor, RoundedCornerShape(18.dp))
            .tvFocusable(
                onClick = onClick,
                shape = RoundedCornerShape(18.dp),
                focusBorderColor = if (command.isHighThinking) ThinkingGold else NeonCyan
            )
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = command.title,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            if (command.isHighThinking) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ThinkingGold.copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Thinking HIGH",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ThinkingGold
                    )
                }
            } else {
                Text(
                    text = categoryLabel(command.category),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = command.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "\"${command.commandText}\"",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Category names on screen are Mongolian; the stored keys stay as they are. */
internal fun categoryLabel(category: String): String = when (category) {
    "YouTube" -> "YouTube"
    "Weather" -> "Цаг агаар"
    "Volume" -> "Дуу"
    "Timer" -> "Унтах цаг"
    "App" -> "Апп"
    "Reasoning" -> "Бодож хариулах"
    else -> category
}
