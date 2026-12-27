package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.WeatherInfo
import com.example.ui.TvNavTab
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ThinkingGold
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSurfaceVariant
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TvHeader(
    currentTab: TvNavTab,
    onTabSelected: (TvNavTab) -> Unit,
    weatherInfo: WeatherInfo?,
    volumeLevel: Int,
    isMicActive: Boolean,
    onMicClick: () -> Unit,
    isBackgroundActive: Boolean = false,
    isCompact: Boolean = false,
    profileLabel: String? = null,
    modifier: Modifier = Modifier
) {
    var currentTime by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            currentTime = sdf.format(Date())
            delay(1000)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF070B12).copy(alpha = 0.95f)
                    )
                )
            )
    ) {
        // Upper Status Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isCompact) 16.dp else 32.dp,
                    vertical = if (isCompact) 10.dp else 14.dp
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App Branding & Model Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isCompact) 36.dp else 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvSurface)
                        .border(1.dp, Color(0xFF2A3A52), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    // The Цуурай mark ("Хээ тусгал").
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(com.example.R.drawable.tsuurai_mark),
                        contentDescription = null,
                        modifier = Modifier.size(if (isCompact) 28.dp else 34.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Цуурай",
                            style = if (isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isBackgroundActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(LiveGreen)
                            )
                        }
                    }

                    // Who is watching, when it is not the adult profile.
                    Text(
                        text = when (profileLabel) {
                            "Хүүхэд" -> "Хүүхдийн профайл"
                            "Ахмад" -> "Ахмадын профайл"
                            else -> "Монгол дуут туслах"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (profileLabel != null && profileLabel != "Том хүн") ThinkingGold else com.example.ui.theme.TextSecondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right Status Capsules
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp)
            ) {
                // Weather Pill (Clickable)
                weatherInfo?.let { w ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(TvSurfaceVariant)
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(18.dp))
                            .tvFocusable(onClick = { onTabSelected(TvNavTab.WEATHER) }, shape = RoundedCornerShape(18.dp))
                            .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = "Weather",
                            tint = NeonCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isCompact) "${w.temperature.toInt()}°C" else "${w.temperature.toInt()}°C • ${w.cityName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Clock (TV mode only)
                if (!isCompact) {
                    Text(
                        text = currentTime,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // Volume Capsule (TV mode only)
                if (!isCompact) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(TvSurfaceVariant)
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(18.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Volume",
                            tint = ElectricViolet,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$volumeLevel%",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }

                // Quick Mic Button
                Box(
                    modifier = Modifier
                        .size(if (isCompact) 38.dp else 42.dp)
                        .clip(CircleShape)
                        .background(
                            brush = if (isMicActive) {
                                Brush.linearGradient(listOf(NeonCyan, Color(0xFF00B0FF)))
                            } else {
                                Brush.linearGradient(listOf(ElectricViolet, ElectricIndigo))
                            }
                        )
                        .tvFocusable(
                            onClick = onMicClick,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Microphone",
                        tint = if (isMicActive) Color.Black else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Settings Direct Shortcut
                Box(
                    modifier = Modifier
                        .size(if (isCompact) 38.dp else 42.dp)
                        .clip(CircleShape)
                        .background(if (currentTab == TvNavTab.SETTINGS) NeonCyan.copy(alpha = 0.25f) else TvSurfaceVariant)
                        .border(
                            1.dp,
                            if (currentTab == TvNavTab.SETTINGS) NeonCyan else Color(0xFF334155),
                            CircleShape
                        )
                        .tvFocusable(
                            onClick = { onTabSelected(TvNavTab.SETTINGS) },
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Тохиргоо",
                        tint = if (currentTab == TvNavTab.SETTINGS) NeonCyan else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 10-Foot TV Navigation Pills (Displayed in Wide/Landscape/TV mode)
        if (!isCompact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Settings is the gear button above, so the row fits without scrolling.
                TvNavTab.entries.filter { it != TvNavTab.SETTINGS }.forEach { tab ->
                    val isSelected = currentTab == tab
                    val icon = when (tab) {
                        TvNavTab.ASSISTANT -> Icons.Default.Mic
                        TvNavTab.WEATHER -> Icons.Default.Cloud
                        TvNavTab.PHONE -> Icons.Default.QrCode
                        TvNavTab.QUICK_ACTIONS -> Icons.Default.Bolt
                        TvNavTab.AMBIENT -> Icons.Default.Bedtime
                        TvNavTab.CHANNELS -> Icons.Default.Tv
                        TvNavTab.FAMILY -> Icons.Default.FamilyRestroom
                        TvNavTab.SETTINGS -> Icons.Default.Settings
                    }

                    TvNavTabPill(
                        title = tab.title,
                        icon = icon,
                        isSelected = isSelected,
                        onClick = { onTabSelected(tab) }
                    )
                }
            }
        }
    }
}

@Composable
fun TvNavTabPill(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    // Selected: filled cyan. Focused (remote): white ring from tvFocusable. Never the same look.
    val bg = if (isSelected) NeonCyan else TvSurface
    val borderCol = if (isSelected) NeonCyan else Color(0xFF2A3A52)

    // Focus first, then the pill's own fill inside it: with the fill outside the focus layer the
    // selected tab was left blank on the emulator once the remote moved away from it.
    Row(
        modifier = Modifier
            .tvFocusable(onClick = onClick, shape = RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .border(1.5.dp, borderCol, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (isSelected) Color(0xFF04131A) else Color(0xFFCBD5E1),
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) Color(0xFF04131A) else Color(0xFFE2E8F0),
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Mobile / Portrait Mode Bottom Navigation Bar
 * Guarantees that every core destination (AI Туслах, Сувгууд, Цаг агаар, Холболт, Тохиргоо)
 * is immediately accessible without horizontal scrolling or clipping.
 */
@Composable
fun TvBottomNavigationBar(
    currentTab: TvNavTab,
    onTabSelected: (TvNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier
            .testTag("tv_bottom_navigation_bar"),
        containerColor = Color(0xFF0B111D),
        contentColor = Color.White,
        tonalElevation = 12.dp
    ) {
        val navItems = listOf(
            TvNavTab.ASSISTANT to Icons.Default.Mic,
            TvNavTab.WEATHER to Icons.Default.Cloud,
            TvNavTab.PHONE to Icons.Default.QrCode,
            TvNavTab.FAMILY to Icons.Default.FamilyRestroom,
            TvNavTab.SETTINGS to Icons.Default.Settings
        )

        navItems.forEach { (tab, icon) ->
            val isSelected = currentTab == tab
            val label = when (tab) {
                TvNavTab.ASSISTANT -> "AI Туслах"
                TvNavTab.WEATHER -> "Цаг агаар"
                TvNavTab.PHONE -> "Утас"
                TvNavTab.QUICK_ACTIONS -> "Тушаалууд"
                TvNavTab.SETTINGS -> "Тохиргоо"
                else -> tab.title
            }

            NavigationBarItem(
                selected = isSelected,
                onClick = { onTabSelected(tab) },
                icon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier.size(22.dp)
                    )
                },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = NeonCyan,
                    selectedTextColor = NeonCyan,
                    unselectedIconColor = Color(0xFF64748B),
                    unselectedTextColor = Color(0xFF64748B),
                    indicatorColor = NeonCyan.copy(alpha = 0.16f)
                )
            )
        }
    }
}
