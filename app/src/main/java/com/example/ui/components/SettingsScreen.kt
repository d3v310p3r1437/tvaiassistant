package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.assistant.ModelRouter
import com.example.data.live.LiveConversation
import com.example.data.live.VoiceSettings
import com.example.service.GeminiSpeech
import com.example.ui.theme.DangerRed
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TvSurface

@Composable
fun SettingsScreen(
    speechLanguage: String,
    onToggleLanguage: () -> Unit,
    forceHighThinking: Boolean,
    onToggleForceHighThinking: () -> Unit,
    isBackgroundServiceRunning: Boolean,
    onToggleBackgroundService: () -> Unit,
    isAiConfigured: Boolean,
    preferGeminiTranscription: Boolean,
    onTogglePreferGeminiTranscription: () -> Unit,
    sleepTimerMinutes: Int?,
    onCancelSleepTimer: () -> Unit,
    isTtsEnabled: Boolean,
    onToggleTts: () -> Unit,
    liveMode: Boolean,
    onToggleLiveMode: () -> Unit,
    voiceSettings: VoiceSettings,
    onNextVoice: () -> Unit,
    onNextPace: () -> Unit,
    onToggleInterruptions: () -> Unit,
    useGeminiVoice: Boolean,
    onToggleGeminiVoice: () -> Unit,
    onPreviewVoice: () -> Unit,
    onResetAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Тохиргоо",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        InfoRow(
            title = "AI холболт",
            body = if (isAiConfigured) {
                "Gemini холбогдсон. Энгийн асуултад шуурхай, \"тайлбарла\" гэх мэт асуултад гүнзгий бодож хариулна."
            } else {
                "Firebase тохируулаагүй тул Gemini ажиллахгүй. Одоогоор дуу, апп нээх, унтах цаг зэрэг энгийн тушаал л ажиллана."
            },
            ok = isAiConfigured
        )

        ToggleRow(
            title = "Шууд яриа",
            body = if (isAiConfigured) {
                "Микрофоныг дарахад Цуурайтай тасралтгүй ярилцана, монголоор дуугаар хариулна. " +
                    "30 секунд чимээгүй бол өөрөө зогсоно."
            } else {
                "Firebase тохируулсны дараа ажиллана. Одоо микрофон нэг удаад нэг тушаал сонсоно."
            },
            checked = liveMode && isAiConfigured,
            onToggle = onToggleLiveMode
        )

        ActionRow(
            title = "Хоолой: ${voiceSettings.voice}",
            body = "Дарж дараагийн хоолой руу шилжинэ (Gemini-ийн 30 хоолой). Шинэ хоолой дараагийн ярианаас эхэлнэ.",
            onClick = onNextVoice
        )

        ActionRow(
            title = "Ярих хурд: ${voiceSettings.pace.label}",
            body = "Дарж Удаан, Хэвийн, Хурдан хооронд сэлгэнэ.",
            onClick = onNextPace
        )

        ToggleRow(
            title = "Яриаг таслан ярих",
            body = "Туслах ярьж байхад та ярьж эхэлбэл тэр шууд зогсоно. Унтраавал туслах ярьж дуустал микрофон хаалттай.",
            checked = voiceSettings.allowInterruptions,
            onToggle = onToggleInterruptions
        )

        ToggleRow(
            title = "Монгол текстийг Gemini хоолойгоор унших",
            body = "ТВ-д монгол хоолой байхгүй үед ${GeminiSpeech.MODEL_TTS}-ээр уншина. Дуудлага бүр төлбөртэй.",
            checked = useGeminiVoice,
            onToggle = onToggleGeminiVoice
        )

        ActionRow(
            title = "Хоолойг сонсох",
            body = "Сонгосон хоолой, хурдаар жишээ өгүүлбэр уншина.",
            onClick = onPreviewVoice
        )

        ToggleRow(
            title = "Ярих хэл",
            body = if (speechLanguage == "mn-MN") "Монгол (mn-MN)" else "English (en-US)",
            checked = speechLanguage == "mn-MN",
            onToggle = onToggleLanguage
        )

        ToggleRow(
            title = "Үргэлж гүнзгий бодох",
            body = "Асуулт бүрт ${ModelRouter.MODEL_DEEP}-г ашиглана. Удаан, илүү үнэтэй. Унтраалттай үед зөвхөн \"тайлбарла\", \"яагаад\" гэх мэт асуултад ашиглана.",
            checked = forceHighThinking,
            onToggle = onToggleForceHighThinking
        )

        ToggleRow(
            title = "Дуугаар хариулах",
            body = "Хариултыг ТВ-ээр чанга уншина. Уншиж байх үед микрофон сонсохгүй.",
            checked = isTtsEnabled,
            onToggle = onToggleTts
        )

        ToggleRow(
            title = "Яриаг Gemini-ээр бичүүлэх",
            body = "ТВ-ийн дуу таних систем монгол хэлийг сайн танихгүй бол асаана. Таны яриаг бичиж Gemini руу илгээнэ.",
            checked = preferGeminiTranscription,
            onToggle = onTogglePreferGeminiTranscription
        )

        ToggleRow(
            title = "Арын горимд сонсох",
            body = if (isBackgroundServiceRunning) {
                "Микрофон асаалттай, тушаал бүрийн дараа дахин сонсоно. Мэдэгдэл дээр харагдана."
            } else {
                "Унтраалттай. Асаавал бусад апп үзэж байхад ч сонсоно. Апп нээх, YouTube тоглуулах нь туслахын дэлгэц нээлттэй үед л болно."
            },
            checked = isBackgroundServiceRunning,
            onToggle = onToggleBackgroundService
        )

        if (sleepTimerMinutes != null) {
            ActionRow(
                title = "Унтах цаг: $sleepTimerMinutes минут үлдсэн",
                body = "Хугацаа дуусахад дууг хааж, амрах горимд шилжинэ. Цуцлах бол дарна уу.",
                onClick = onCancelSleepTimer
            )
        }

        ActionRow(
            title = "Яриаг шинээр эхлэх",
            body = "Өмнөх асуултуудыг мартаж, туслахыг анхны байдалд оруулна.",
            onClick = onResetAssistant
        )
    }
}

@Composable
private fun RowShell(onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    var modifier: Modifier = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(TvSurface)
        .border(1.dp, Color(0xFF1E293B), shape)
    if (onClick != null) modifier = modifier.tvFocusable(onClick = onClick, shape = shape)
    Row(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun RowText(title: String, body: String, modifier: Modifier = Modifier, bodyColor: Color = TextSecondary) {
    Column(modifier = modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(modifier = Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = bodyColor)
    }
}

@Composable
private fun ToggleRow(title: String, body: String, checked: Boolean, onToggle: () -> Unit) {
    RowShell(onClick = onToggle) {
        RowText(title, body, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(16.dp))
        // The row is the one focus stop; the switch only shows the state.
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = NeonCyan)
        )
    }
}

@Composable
private fun ActionRow(title: String, body: String, onClick: () -> Unit) {
    RowShell(onClick = onClick) {
        RowText(title, body, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun InfoRow(title: String, body: String, ok: Boolean) {
    RowShell(onClick = null) {
        RowText(title, body, modifier = Modifier.weight(1f), bodyColor = if (ok) LiveGreen else DangerRed)
    }
}
