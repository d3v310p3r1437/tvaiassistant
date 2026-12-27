package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.companion.CompanionUiState
import com.example.companion.PairedDevice
import com.example.companion.QrMatrix
import com.example.relay.RelayStatus
import com.example.relay.RelayUiState
import com.example.ui.theme.DangerRed
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TvSurface
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** The "Утас холбох" screen: a real one-time QR and the list of paired phones. */
@Composable
fun PhoneCompanionScreen(
    state: CompanionUiState,
    onNewCode: () -> Unit,
    onRemoveDevice: (String) -> Unit,
    relay: RelayUiState,
    onNewRelayCode: () -> Unit,
    onRemoveRelayPhone: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val secondsLeft = ((state.tokenExpiresAt - now) / 1000).coerceAtLeast(0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Утсаа холбох", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)

        if (state.problem != null) {
            Text(state.problem, color = DangerRed, style = MaterialTheme.typography.titleMedium)
        }

        if (state.running && state.pairingUrl != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(12.dp)
                ) {
                    if (secondsLeft > 0) QrImage(state.pairingUrl, Modifier.size(216.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Утас ТВ-тэй нэг Wi-Fi-д байх ёстой.", color = Color.White)
                    Text("2. Утасныхаа камераар QR-ыг уншуулж, нээгдсэн хуудсыг ашиглана. Юу ч суулгах шаардлагагүй.", color = Color.White)
                    Text(
                        if (secondsLeft > 0) "Код ${secondsLeft / 60}:${"%02d".format(secondsLeft % 60)}-ийн дараа хүчингүй болно, нэг л удаа ажиллана."
                        else "Кодын хугацаа дууссан.",
                        color = if (secondsLeft > 0) TextSecondary else DangerRed
                    )
                    Text("Хаяг: ${state.address}", color = TextSecondary)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, NeonCyan, RoundedCornerShape(12.dp))
                            .tvFocusable(onClick = onNewCode, shape = RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) { Text("Шинэ код гаргах", color = NeonCyan, fontWeight = FontWeight.Bold) }
                }
            }
            Text(
                "Утаснаас текст, YouTube холбоос илгээж, дуу болон пультыг удирдана. Дуугаар хэлэхдээ утасныхаа гарын микрофоныг ашиглана. " +
                    "Утасны микрофоноор шууд ярих бол доорх \"Интернэтээр\" холболтыг ашиглана. Холболт туслахын дэлгэц нээлттэй үед л ажиллана.",
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium
            )
        } else if (state.problem == null) {
            Text("Утасны холболтыг эхлүүлж байна...", color = TextSecondary)
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text("Wi-Fi-аар холбогдсон утаснууд", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        if (state.devices.isEmpty()) {
            Text("Одоогоор холбогдсон утас алга.", color = TextSecondary)
        }
        state.devices.forEach { device -> PhoneRow(device) { onRemoveDevice(device.id) } }

        Spacer(modifier = Modifier.height(12.dp))
        Text("Интернэтээр (өөр сүлжээ, утасны микрофон)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
        val relaySecondsLeft = ((relay.codeExpiresAt - now) / 1000).coerceAtLeast(0)
        when {
            relay.status == RelayStatus.READY && relay.pairingUrl != null -> {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(12.dp)
                    ) {
                        if (relaySecondsLeft > 0) QrImage(relay.pairingUrl, Modifier.size(216.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1. Утас ямар ч сүлжээнд байж болно (мобайл интернэт ч болно).", color = Color.White)
                        Text("2. QR-ыг уншуулж нээгдсэн хуудсаас утасныхаа микрофоноор ярьж, тушаал илгээнэ.", color = Color.White)
                        Text(
                            if (relaySecondsLeft > 0) "Код ${relaySecondsLeft / 60}:${"%02d".format(relaySecondsLeft % 60)}-ийн дараа хүчингүй болно, нэг утсанд л ажиллана."
                            else "Кодын хугацаа дууссан.",
                            color = if (relaySecondsLeft > 0) TextSecondary else DangerRed
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, NeonCyan, RoundedCornerShape(12.dp))
                                .tvFocusable(onClick = onNewRelayCode, shape = RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) { Text("Шинэ код гаргах", color = NeonCyan, fontWeight = FontWeight.Bold) }
                    }
                }
                Text(
                    "Тушаал Firebase-ээр дамжина. Холболт туслахын дэлгэц нээлттэй үед ажиллана; хаалттай үед илгээсэн тушаалыг 2 минутын дотор нээвэл гүйцэтгэнэ.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            relay.status == RelayStatus.ERROR -> Text(relay.message ?: "Алдаа гарлаа.", color = DangerRed)
            relay.status == RelayStatus.UNAVAILABLE -> Text(relay.message ?: "", color = TextSecondary)
            else -> Text("Firebase-д холбогдож байна...", color = TextSecondary)
        }
        if (relay.phones.isNotEmpty()) {
            Text("Интернэтээр холбогдсон утаснууд", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
            relay.phones.forEach { phone -> PhoneRow(phone) { onRemoveRelayPhone(phone.id) } }
        }
    }
}

@Composable
private fun PhoneRow(device: PairedDevice, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TvSurface)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(device.name, color = Color.White, fontWeight = FontWeight.Bold)
            Text(
                "Холбосон: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(device.pairedAt)),
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, DangerRed, RoundedCornerShape(10.dp))
                .tvFocusable(onClick = onRemove, shape = RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) { Text("Салгах", color = DangerRed) }
    }
}

@Composable
private fun QrImage(content: String, modifier: Modifier) {
    val matrix = remember(content) { QrMatrix.encode(content) }
    Canvas(modifier = modifier) {
        val cell = size.minDimension / matrix.size
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix.get(x, y)) {
                    drawRect(Color.Black, topLeft = Offset(x * cell, y * cell), size = Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}
