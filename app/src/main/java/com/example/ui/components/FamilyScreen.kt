package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.example.data.assistant.InstalledApp
import com.example.family.FamilyManager
import com.example.family.FamilyUiState
import com.example.family.Favorite
import com.example.family.FavoriteKind
import com.example.family.ProfileType
import com.example.family.Reminder
import com.example.ui.theme.DangerRed
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TvSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The "Гэр бүл" tab: profiles, morning brief, child limits, parent PIN, favourites, reminders. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyScreen(
    state: FamilyUiState,
    installedApps: List<InstalledApp>,
    onSelectProfile: (ProfileType) -> Unit,
    onPlayBrief: () -> Unit,
    onSetAutoBrief: (Boolean) -> Unit,
    onSetAmbientPhotos: (Boolean) -> Unit,
    onSetLimit: (Int) -> Unit,
    onSetAppAllowed: (String, Boolean) -> Unit,
    onSetPin: (newPin: String, currentPin: String?) -> String,
    onClearPin: (currentPin: String) -> String,
    onRunFavorite: (Favorite) -> Unit,
    onRemoveFavorite: (Favorite) -> Unit,
    onClearFavorites: () -> Unit,
    onRemoveReminder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pinEditor by remember { mutableStateOf<PinEditorStep?>(null) }
    var pinMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Heading("Хэн үзэж байна?")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileType.entries.forEach { type ->
                Chip(
                    text = type.label,
                    selected = state.profile == type,
                    onClick = { onSelectProfile(type) }
                )
            }
        }
        Hint(
            when (state.profile) {
                ProfileType.ADULT -> "Бүх боломж нээлттэй."
                ProfileType.CHILD -> "Хүүхдийн профайл: зөвхөн зөвшөөрсөн апп, YouTube-ийн оронд YouTube Kids, түүх хадгалахгүй." +
                    (state.childMinutesLeft?.let { " Өнөөдөр $it минут үлдсэн." } ?: "")
                ProfileType.ELDER -> "Ахмадын профайл: том үсэг, удаан тод дуу, хариулт бүрийг чанга уншина."
            }
        )

        Heading("Өглөөний товч")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("Одоо сонсох", selected = false, onClick = onPlayBrief)
            Chip(
                if (state.autoBrief) "Өглөө бүр: асаалттай" else "Өглөө бүр: унтраалттай",
                selected = state.autoBrief,
                onClick = { onSetAutoBrief(!state.autoBrief) }
            )
        }
        Hint("Огноо, цаг агаар, агаарын чанар, өнөөдрийн сануулга; 1 минутаас богино. Өглөө 5–11 цагийн хооронд туслахыг анх нээхэд нэг удаа уншина. Монгол мэдээ одоогоор ороогүй: унших эрхтэй эх сурвалж сонгоогүй.")
        Hint(com.example.data.api.AirQualityService.ATTRIBUTION)

        Heading("Амрах горим")
        Chip(
            if (state.ambientPhotos) "Өдрийн зураг: асаалттай" else "Өдрийн зураг: унтраалттай",
            selected = state.ambientPhotos,
            onClick = { onSetAmbientPhotos(!state.ambientPhotos) }
        )
        Hint("Wikipedia-гийн өдрийн зураг (Wikimedia Commons), зохиогч ба лицензийг нь дэлгэцэнд бичнэ. Унтраавал зураг татахгүй.")

        Heading("Хүүхдийн тохиргоо")
        Text("Өдрийн хязгаар", color = Color.White)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FamilyManager.LIMIT_CHOICES.forEach { minutes ->
                Chip(
                    if (minutes == 0) "Хязгааргүй" else "$minutes мин",
                    selected = state.child.dailyLimitMinutes == minutes,
                    onClick = { onSetLimit(minutes) }
                )
            }
        }
        Hint(
            "Өнөөдөр ${state.childMinutesUsed} минут ашигласан. Хугацаа дуусахад ТВ-ийн дууг хааж, туслахыг түгжинэ. " +
                "Android энгийн апп-д бусад аппыг хаахыг зөвшөөрдөггүй тул бүрэн хяналтыг Google TV-ийн хүүхдийн профайл эсвэл Family Link өгнө."
        )
        Text("Хүүхэд нээж болох апп", color = Color.White)
        if (installedApps.isEmpty()) Hint("Апп олдсонгүй.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            installedApps.forEach { app ->
                val allowed = app.packageName in state.child.allowedPackages
                Chip(
                    (if (allowed) "✓ " else "") + app.label,
                    selected = allowed,
                    onClick = { onSetAppAllowed(app.packageName, !allowed) }
                )
            }
        }

        Heading("Эцэг эхийн PIN")
        Hint(
            if (state.pinSet) "PIN тохируулсан. Хүүхдийн профайлаас гарах, тохиргоо, утас холбох, энэ цэсийг нээхэд асууна."
            else "PIN тохируулаагүй тул хүүхэд профайлаа өөрөө сольж чадна."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Chip(if (state.pinSet) "PIN солих" else "PIN тохируулах", selected = false, onClick = {
                pinMessage = null
                pinEditor = if (state.pinSet) PinEditorStep.Current(PinGoal.CHANGE) else PinEditorStep.New(null)
            })
            if (state.pinSet) {
                Chip("PIN устгах", selected = false, onClick = {
                    pinMessage = null
                    pinEditor = PinEditorStep.Current(PinGoal.REMOVE)
                })
            }
        }
        pinMessage?.let { Text(it, color = NeonCyan) }
        pinEditor?.let { step ->
            PinPad(
                title = when (step) {
                    is PinEditorStep.Current -> "Одоогийн PIN"
                    is PinEditorStep.New -> "Шинэ PIN (4–6 орон)"
                    is PinEditorStep.Confirm -> "Шинэ PIN-ээ дахин оруулна уу"
                },
                error = null,
                onSubmit = { entered ->
                    when (step) {
                        is PinEditorStep.Current ->
                            if (step.goal == PinGoal.REMOVE) {
                                pinMessage = onClearPin(entered)
                                pinEditor = null
                            } else {
                                pinEditor = PinEditorStep.New(entered)
                            }
                        is PinEditorStep.New -> pinEditor = PinEditorStep.Confirm(step.current, entered)
                        is PinEditorStep.Confirm -> {
                            pinMessage = if (entered == step.newPin) onSetPin(step.newPin, step.current) else "Хоёр PIN таарсангүй."
                            pinEditor = null
                        }
                    }
                },
                onCancel = { pinEditor = null }
            )
        }

        Heading("Дуртай (санах ой)")
        Hint("Хамгийн их нээсэн апп, YouTube хайлт энэ ТВ дээр л хадгалагдана. Хүүхдийн профайлд хадгалахгүй.")
        if (state.favorites.isEmpty()) Hint("Одоогоор хоосон.")
        state.favorites.forEach { item ->
            ItemRow(
                title = (if (item.kind == FavoriteKind.APP) "Апп: " else "YouTube: ") + item.value,
                subtitle = "${item.count} удаа",
                action = "Нээх",
                onAction = { onRunFavorite(item) },
                onRemove = { onRemoveFavorite(item) }
            )
        }
        if (state.favorites.isNotEmpty()) Chip("Бүх түүхийг устгах", selected = false, onClick = onClearFavorites)

        Heading("Сануулга")
        Hint("Дуугаар нэмнэ: \"Маргааш 8 цагт эм уухыг сануул\", \"Өдөр бүр 21:00-д хүүхдээ унтуул гэж сануул\".")
        if (state.reminders.isEmpty()) Hint("Сануулга алга.")
        state.reminders.forEach { r -> ReminderRow(r) { onRemoveReminder(r.id) } }
    }
}

private sealed interface PinEditorStep {
    data class Current(val goal: PinGoal) : PinEditorStep
    data class New(val current: String?) : PinEditorStep
    data class Confirm(val current: String?, val newPin: String) : PinEditorStep
}

private enum class PinGoal { CHANGE, REMOVE }

@Composable
private fun ReminderRow(r: Reminder, onRemove: () -> Unit) {
    val whenText = if (r.daily) "Өдөр бүр ${r.timeText}"
    else SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(r.atMillis))
    ItemRow(title = r.text, subtitle = whenText, action = null, onAction = {}, onRemove = onRemove)
}

@Composable
private fun ItemRow(title: String, subtitle: String, action: String?, onAction: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TvSurface)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        if (action != null) {
            Chip(action, selected = false, onClick = onAction)
            Spacer(modifier = Modifier.width(10.dp))
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, DangerRed, RoundedCornerShape(10.dp))
                .tvFocusable(onClick = onRemove, shape = RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) { Text("Устгах", color = DangerRed) }
    }
}

@Composable
internal fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)

@Composable
internal fun Hint(text: String) = Text(text, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) NeonCyan.copy(alpha = 0.22f) else TvSurface)
            .border(1.dp, if (selected) NeonCyan else Color(0xFF334155), RoundedCornerShape(12.dp))
            .tvFocusable(onClick = onClick, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) { Text(text, color = if (selected) NeonCyan else Color.White, fontWeight = FontWeight.Bold) }
}
