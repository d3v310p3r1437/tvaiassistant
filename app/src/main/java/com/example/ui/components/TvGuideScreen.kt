package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.tvguide.TvGuide
import com.example.ui.TvGuideUiState
import com.example.ui.theme.TvSurface

/**
 * The "ТВ суваг" tab: which licensed TV app to open (Voo, Look TV, MOTV.mn) and favourite
 * channels for the home-screen row. There is no programme schedule here on purpose.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvGuideScreen(
    state: TvGuideUiState,
    onWatch: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSetProvider: (String?) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Heading("Үндсэн ТВ апп")
        if (state.installedProviders.isEmpty()) {
            Hint("Энэ ТВ дээр Voo, Look TV, MOTV.mn апп олдсонгүй. Туслах өөрөө урсгал тоглуулдаггүй тул эдгээрийн аль нэгийг суулгана уу.")
        } else {
            Hint("\"MNB үз\" гэхэд энэ апп нээгдэнэ. Сувгаа апп дотроос сонгоно.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("Тухай бүрт асуух", selected = state.preferredProviderId == null, onClick = { onSetProvider(null) })
                state.installedProviders.forEach { p ->
                    Chip(p.name, selected = state.preferredProviderId == p.id, onClick = { onSetProvider(p.id) })
                }
            }
        }

        Heading("Сувгууд")
        Hint("☆ дарж дуртай сувгаа тэмдэглэнэ. Тэдгээр нь ТВ-ийн нүүр дэлгэцийн \"Цуурай\" мөрөнд гарна (${TvGuideStoreLimits.MAX} хүртэл).")
        // A grid of channel cards: four to a row on a 1080p TV, so the whole list fits on about one screen.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TvGuide.CHANNELS.forEach { channel ->
                val favorite = channel.id in state.favorites
                Column(
                    modifier = Modifier
                        .width(205.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(TvSurface)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            channel.name,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        if (favorite) Text("★", color = com.example.ui.theme.AmberGold, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Үзэх", selected = false, onClick = { onWatch(channel.id) })
                        Chip(if (favorite) "★" else "☆", selected = favorite, onClick = { onToggleFavorite(channel.id) })
                    }
                }
            }
        }

        Heading("Хөтөлбөрийн хуваарь")
        Hint(TvGuide.NO_SCHEDULE)
        Hint("Нэвтрүүлэг сануулах бол: \"Өнөөдөр 20:00-д MNB-ийн мэдээг сануул\". Цаг болоход сувгийг нээх товч гарна.")
    }
}

private object TvGuideStoreLimits { const val MAX = com.example.tvguide.TvGuideStore.MAX_FAVORITES }
