package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSurfaceElevated

@Composable
fun PhoneCompanionDialog(
    pairingPin: String,
    isPhoneConnected: Boolean,
    onRegeneratePin: () -> Unit,
    onSimulateConnect: () -> Unit,
    onVoiceCommandFromPhone: (String) -> Unit,
    onVolumeAdjust: (Int) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    var phoneInputText by remember { mutableStateOf("") }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isNarrow = maxWidth < 700.dp

        if (isNarrow) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                PairingQrCard(
                    pairingPin = pairingPin,
                    isPhoneConnected = isPhoneConnected,
                    onRegeneratePin = onRegeneratePin,
                    onSimulateConnect = onSimulateConnect,
                    modifier = Modifier.fillMaxWidth()
                )

                PhoneRemoteCard(
                    phoneInputText = phoneInputText,
                    onInputTextChange = { phoneInputText = it },
                    onVoiceCommand = {
                        onVoiceCommandFromPhone(it)
                        phoneInputText = ""
                    },
                    onVolumeAdjust = onVolumeAdjust,
                    onToggleMute = onToggleMute,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                PairingQrCard(
                    pairingPin = pairingPin,
                    isPhoneConnected = isPhoneConnected,
                    onRegeneratePin = onRegeneratePin,
                    onSimulateConnect = onSimulateConnect,
                    modifier = Modifier.weight(1f)
                )

                PhoneRemoteCard(
                    phoneInputText = phoneInputText,
                    onInputTextChange = { phoneInputText = it },
                    onVoiceCommand = {
                        onVoiceCommandFromPhone(it)
                        phoneInputText = ""
                    },
                    onVolumeAdjust = onVolumeAdjust,
                    onToggleMute = onToggleMute,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PairingQrCard(
    pairingPin: String,
    isPhoneConnected: Boolean,
    onRegeneratePin: () -> Unit,
    onSimulateConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(TvSurface)
            .border(1.5.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Төхөөрөмж холболт (Pairing)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Status chip
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isPhoneConnected) LiveGreen.copy(alpha = 0.2f) else Color(0xFF334155))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isPhoneConnected) LiveGreen else Color(0xFF94A3B8))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isPhoneConnected) "Холбогдсон" else "Хүлээж байна",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPhoneConnected) LiveGreen else Color(0xFFCBD5E1),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Canvas Generated Stylized QR Code
        Box(
            modifier = Modifier
                .size(170.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            StylizedQrCanvas(pairingPin)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "Холбох PIN код:",
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF94A3B8)
        )

        Text(
            text = pairingPin,
            style = MaterialTheme.typography.displayMedium.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = 4.sp,
                fontSize = 36.sp
            ),
            fontWeight = FontWeight.Black,
            color = NeonCyan
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Гар утасныхаа камераар QR кодыг уншуулж эсвэл PIN кодыг оруулан утасны микрофоноор ТВ-ээ удирдана уу.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
            lineHeight = 16.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onRegeneratePin,
                colors = ButtonDefaults.buttonColors(containerColor = TvSurfaceElevated),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.tvFocusable(onClick = onRegeneratePin)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Шинэ PIN")
            }

            if (!isPhoneConnected) {
                Button(
                    onClick = onSimulateConnect,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.tvFocusable(onClick = onSimulateConnect)
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Connect", tint = Color.Black)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Холбох", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PhoneRemoteCard(
    phoneInputText: String,
    onInputTextChange: (String) -> Unit,
    onVoiceCommand: (String) -> Unit,
    onVolumeAdjust: (Int) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(TvSurfaceElevated)
            .border(1.5.dp, ElectricViolet.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.PhoneAndroid, contentDescription = "Phone", tint = ElectricViolet)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Утасны Алсын Удирдлага (Companion)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Phone Voice Input Bar
        OutlinedTextField(
            value = phoneInputText,
            onValueChange = onInputTextChange,
            label = { Text("Утаснаас дуут тушаал бичих / ярих") },
            placeholder = { Text("ж.нь: YouTube дээр дуу тавь...") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = Color(0xFF334155),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = {
                if (phoneInputText.isNotBlank()) {
                    onVoiceCommand(phoneInputText)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusable(onClick = {
                    if (phoneInputText.isNotBlank()) {
                        onVoiceCommand(phoneInputText)
                    }
                }),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
        ) {
            Icon(Icons.Default.Mic, contentDescription = "Send Voice", tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Илгээх", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Virtual D-Pad for Couch Remote
        Text(
            text = "Виртуал Пульт (D-Pad)",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF94A3B8)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Directional Pad
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(
                    onClick = { onVolumeAdjust(5) },
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(TvSurface)
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up", tint = NeonCyan)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = { onVolumeAdjust(-5) },
                        modifier = Modifier.size(36.dp).clip(CircleShape).background(TvSurface)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Left", tint = NeonCyan)
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(NeonCyan),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("OK", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                    IconButton(
                        onClick = { onVolumeAdjust(5) },
                        modifier = Modifier.size(36.dp).clip(CircleShape).background(TvSurface)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Right", tint = NeonCyan)
                    }
                }
                IconButton(
                    onClick = { onVolumeAdjust(-5) },
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(TvSurface)
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down", tint = NeonCyan)
                }
            }

            // Volume Controls on Phone Remote
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onVolumeAdjust(10) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TvSurface)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Vol+", tint = NeonCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Дуу +10%")
                }
                Button(
                    onClick = { onVolumeAdjust(-10) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TvSurface)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = "Vol-", tint = NeonCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Дуу -10%")
                }
                Button(
                    onClick = onToggleMute,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TvSurface)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeMute, contentDescription = "Mute", tint = Color(0xFFFF5252))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Чимээгүй", color = Color(0xFFFF5252))
                }
            }
        }
    }
}

@Composable
fun StylizedQrCanvas(pin: String) {
    Canvas(modifier = Modifier.size(145.dp)) {
        val gridSize = 15
        val cellSize = size.width / gridSize
        val hash = pin.hashCode()

        // Background
        drawRect(Color.White)

        // Draw 3 Corner Finder Patterns (standard QR markers)
        drawFinderPattern(0f, 0f, cellSize)
        drawFinderPattern((gridSize - 5) * cellSize, 0f, cellSize)
        drawFinderPattern(0f, (gridSize - 5) * cellSize, cellSize)

        // Dynamic QR cell dots based on PIN hash
        for (row in 0 until gridSize) {
            for (col in 0 until gridSize) {
                // Skip finder pattern zones
                val inTopLeft = row < 5 && col < 5
                val inTopRight = row < 5 && col >= gridSize - 5
                val inBottomLeft = row >= gridSize - 5 && col < 5
                if (inTopLeft || inTopRight || inBottomLeft) continue

                val isDot = ((hash shr ((row * 3 + col) % 30)) and 1) == 1 || (row + col) % 3 == 0
                if (isDot) {
                    drawRoundRect(
                        color = Color.Black,
                        topLeft = Offset(col * cellSize + 1.5f, row * cellSize + 1.5f),
                        size = Size(cellSize - 3f, cellSize - 3f),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFinderPattern(
    x: Float,
    y: Float,
    cellSize: Float
) {
    val sizePx = cellSize * 5
    // Outer black box
    drawRoundRect(
        color = Color.Black,
        topLeft = Offset(x, y),
        size = Size(sizePx, sizePx),
        cornerRadius = CornerRadius(4f, 4f)
    )
    // Inner white box
    val innerOffset = cellSize * 1
    val innerSize = cellSize * 3
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(x + innerOffset, y + innerOffset),
        size = Size(innerSize, innerSize),
        cornerRadius = CornerRadius(2f, 2f)
    )
    // Center black dot
    val centerOffset = cellSize * 1.8f
    val centerSize = cellSize * 1.4f
    drawRoundRect(
        color = Color.Black,
        topLeft = Offset(x + centerOffset, y + centerOffset),
        size = Size(centerSize, centerSize),
        cornerRadius = CornerRadius(2f, 2f)
    )
}
