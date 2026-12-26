package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.WeatherInfo
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ThinkingGold
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSurfaceElevated

@Composable
fun WeatherOverlay(
    weatherInfo: WeatherInfo?,
    errorMessage: String? = null,
    onCitySelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cities = listOf("Улаанбаатар", "Дархан", "Эрдэнэт", "Чойбалсан", "London", "Tokyo")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        if (errorMessage != null || weatherInfo == null) {
            Text(
                text = errorMessage ?: "Цаг агаарын мэдээллийг Open-Meteo-оос авч байна...",
                style = MaterialTheme.typography.titleMedium,
                color = if (errorMessage != null) Color(0xFFF87171) else Color(0xFFCBD5E1),
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }

        if (weatherInfo != null) {
        val weather: WeatherInfo = weatherInfo
        // Weather Hero Banner with Adaptive Layout
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF0F2037),
                            Color(0xFF162544),
                            Color(0xFF0B1422)
                        )
                    )
                )
                .border(1.5.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
        ) {
            val isNarrow = maxWidth < 560.dp

            if (isNarrow) {
                // Adaptive Compact / Portrait Stack
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = weather.cityName,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = weather.conditionDescription,
                                style = MaterialTheme.typography.titleSmall,
                                color = NeonCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(ThinkingGold.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (weather.weatherCode in listOf(0, 1)) Icons.Default.WbSunny else Icons.Default.Cloud,
                                contentDescription = "Weather Icon",
                                tint = ThinkingGold,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Text(
                        text = "${weather.temperature.toInt()}°C",
                        style = MaterialTheme.typography.displayMedium.copy(fontSize = 52.sp),
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WeatherMetricCapsule(
                            icon = Icons.Default.Air,
                            label = "Салхи",
                            value = "%.1f м/с".format(weather.windSpeed),
                            modifier = Modifier.weight(1f)
                        )
                        WeatherMetricCapsule(
                            icon = Icons.Default.WaterDrop,
                            label = "Чийгшил",
                            value = weather.humidity?.let { "$it%" } ?: "—",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                // TV / Landscape Wide Layout
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: City & Big Temperature
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = weather.cityName,
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = weather.conditionDescription,
                            style = MaterialTheme.typography.titleMedium,
                            color = NeonCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "${weather.temperature.toInt()}°C",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp),
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    // Right: Weather Condition Icon + Stats Cards
                    Column(horizontalAlignment = Alignment.End) {
                        Box(
                            modifier = Modifier
                                .size(84.dp)
                                .clip(CircleShape)
                                .background(ThinkingGold.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (weather.weatherCode in listOf(0, 1)) Icons.Default.WbSunny else Icons.Default.Cloud,
                                contentDescription = "Weather Icon",
                                tint = ThinkingGold,
                                modifier = Modifier.size(50.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            WeatherMetricCapsule(
                                icon = Icons.Default.Air,
                                label = "Салхи",
                                value = "%.1f м/с".format(weather.windSpeed)
                            )
                            WeatherMetricCapsule(
                                icon = Icons.Default.WaterDrop,
                                label = "Чийгшил",
                                value = weather.humidity?.let { "$it%" } ?: "—"
                            )
                        }
                    }
                }
            }
        }

        }

        Spacer(modifier = Modifier.height(20.dp))

        // Cities selector shelf for D-Pad
        Text(
            text = "Хот сонгох (Open-Meteo)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(cities) { city ->
                val isSelected = city.equals(weatherInfo?.cityName, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) NeonCyan.copy(alpha = 0.2f) else TvSurface)
                        .border(
                            1.dp,
                            if (isSelected) NeonCyan else Color(0xFF1E293B),
                            RoundedCornerShape(16.dp)
                        )
                        .tvFocusable(
                            onClick = { onCitySelected(city) },
                            shape = RoundedCornerShape(16.dp),
                            focusBorderColor = NeonCyan
                        )
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = city,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) NeonCyan else Color.White,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun WeatherMetricCapsule(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(TvSurfaceElevated)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = NeonCyan,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
