package com.example.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import com.example.data.api.WeatherResult
import com.example.data.api.WeatherService
import com.example.data.assistant.AppMatch
import com.example.data.assistant.AppMatcher
import com.example.data.assistant.AssistantTools
import com.example.data.assistant.InstalledApp
import com.example.data.model.ActionOutcome
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import com.example.data.model.WeatherInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * Carries out assistant actions with the Android APIs a normal app is allowed to use, and reports
 * honestly when it cannot. Every result says whether it really happened.
 *
 * @param canStartActivities whether the assistant screen is in the foreground. Android does not let
 * an app open other apps from the background, so YouTube and app launches need the screen open.
 */
class TvActionExecutor(private val context: Context) {
    private val TAG = "TvActionExecutor"
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    /** Latest weather fetched by a [AssistantActionType.SHOW_WEATHER] action. */
    var lastWeather: WeatherInfo? = null
        private set

    suspend fun execute(action: AssistantAction, canStartActivities: Boolean): ActionOutcome =
        try {
            when (action.type) {
                AssistantActionType.SET_VOLUME -> {
                    val percent = (action.numericValue ?: 50).coerceIn(0, 100)
                    if (setVolume(percent)) ok(action, "Дууг $percent хувь болголоо.")
                    else fail(action, "Дууны түвшинг өөрчилж чадсангүй.")
                }
                AssistantActionType.STEP_VOLUME -> {
                    val delta = if (action.parameter == AssistantTools.DIRECTION_DOWN) -AssistantTools.VOLUME_STEP_PERCENT
                    else AssistantTools.VOLUME_STEP_PERCENT
                    val target = (getCurrentVolumePercent() + delta).coerceIn(0, 100)
                    if (setVolume(target)) ok(action, "Дууг $target хувь болголоо.")
                    else fail(action, "Дууны түвшинг өөрчилж чадсангүй.")
                }
                AssistantActionType.MUTE_VOLUME ->
                    if (setMuted(true)) ok(action, "Дууг хаалаа.") else fail(action, "Дууг хааж чадсангүй.")
                AssistantActionType.UNMUTE_VOLUME ->
                    if (setMuted(false)) ok(action, "Дууг нээлээ.") else fail(action, "Дууг нээж чадсангүй.")
                AssistantActionType.OPEN_APP ->
                    if (!canStartActivities) needsScreen(action) else openApp(action)
                AssistantActionType.PLAY_YOUTUBE ->
                    if (!canStartActivities) needsScreen(action) else openYouTube(action)
                AssistantActionType.SHOW_WEATHER -> weather(action)
                AssistantActionType.CHANGE_CHANNEL -> fail(
                    action,
                    "Шууд ТВ суваг тоглуулах боломж одоогоор байхгүй. Voo, Look TV эсвэл MOTV аппаар үзэх бол \"Voo нээ\" гэж хэлээрэй."
                )
                AssistantActionType.SET_SLEEP_TIMER -> {
                    val minutes = action.numericValue ?: 0
                    if (minutes <= 0) {
                        SleepTimer.cancel()
                        ok(action, "Унтах цагийг цуцаллаа.")
                    } else {
                        SleepTimer.start(minutes) { setMuted(true) }
                        ok(action, "$minutes минутын дараа дууг хааж, дэлгэцийг амрах горимд оруулна. ТВ-ийг өөрөө унтрааж чадахгүй.")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error executing action: ${action.type}", e)
            fail(action, "Үйлдлийг гүйцэтгэхэд алдаа гарлаа.")
        }

    private fun ok(action: AssistantAction, message: String) = ActionOutcome(action, message, true)
    private fun fail(action: AssistantAction, message: String) = ActionOutcome(action, message, false)
    private fun needsScreen(action: AssistantAction) = fail(
        action,
        "Android арын горимоос апп нээхийг зөвшөөрдөггүй. Туслахын дэлгэцийг нээгээд дахин хэлнэ үү."
    )

    private suspend fun weather(action: AssistantAction): ActionOutcome =
        when (val result = WeatherService.fetchWeather(action.query)) {
            is WeatherResult.Success -> {
                lastWeather = result.info
                ok(action, WeatherService.spokenSummary(result.info))
            }
            is WeatherResult.CityNotFound -> fail(action, "\"${result.city}\" нэртэй хот олдсонгүй.")
            is WeatherResult.Failed -> fail(action, "${result.city} хотын цаг агаарыг одоо авч чадсангүй. Интернэтээ шалгана уу.")
        }

    private fun openYouTube(action: AssistantAction): ActionOutcome {
        val encoded = URLEncoder.encode(action.query, "UTF-8")
        val intents = listOf(
            Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE_TV).putExtra("query", action.query),
            Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:results?search_query=$encoded")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) == null) continue
            try {
                context.startActivity(intent)
                return ok(action, "YouTube дээр \"${action.query}\" гэж хайлаа.")
            } catch (e: Exception) {
                Log.w(TAG, "YouTube intent failed: $intent", e)
            }
        }
        return fail(action, "Энэ ТВ дээр YouTube апп эсвэл хөтөч олдсонгүй.")
    }

    private fun openApp(action: AssistantAction): ActionOutcome {
        val pm = context.packageManager
        val apps = launchableApps()
        return when (val match = AppMatcher.match(action.parameter, apps)) {
            is AppMatch.Found -> {
                val intent = pm.getLeanbackLaunchIntentForPackage(match.app.packageName)
                    ?: pm.getLaunchIntentForPackage(match.app.packageName)
                if (intent == null) {
                    fail(action, "${match.app.label} аппыг нээж чадсангүй.")
                } else {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    ok(action, "${match.app.label} нээлээ.")
                }
            }
            is AppMatch.Ambiguous ->
                fail(action, "Аль аппыг нээх вэ: ${match.candidates.joinToString(", ") { it.label }}?")
            AppMatch.NotFound -> fail(action, "\"${action.parameter}\" нэртэй апп энэ ТВ дээр олдсонгүй.")
        }
    }

    private fun launchableApps(): List<InstalledApp> {
        val pm = context.packageManager
        val result = mutableMapOf<String, InstalledApp>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            val infos = try {
                pm.queryIntentActivities(query, PackageManager.MATCH_ALL)
            } catch (e: Exception) {
                emptyList()
            }
            for (info in infos) {
                val pkg = info.activityInfo.packageName
                if (pkg == context.packageName || pkg in result) continue
                result[pkg] = InstalledApp(info.loadLabel(pm).toString(), pkg)
            }
        }
        return result.values.toList()
    }

    fun setVolume(percent: Int): Boolean {
        val am = audioManager ?: return false
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = Math.round(max * percent / 100f).coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        if (target > 0) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        return true
    }

    fun setMuted(muted: Boolean): Boolean {
        val am = audioManager ?: return false
        am.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
            AudioManager.FLAG_SHOW_UI
        )
        return true
    }

    fun isMuted(): Boolean = audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) ?: false

    fun getCurrentVolumePercent(): Int {
        val am = audioManager ?: return 0
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) Math.round(current * 100f / max) else 0
    }

    companion object {
        const val YOUTUBE_TV = "com.google.android.youtube.tv"
    }
}

/**
 * App-wide sleep timer. When it runs out it mutes the TV and tells the screen to switch to the
 * ambient view. A third-party app cannot turn the TV off, so it does not claim to.
 */
object SleepTimer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _minutesLeft = MutableStateFlow<Int?>(null)
    val minutesLeft: StateFlow<Int?> = _minutesLeft.asStateFlow()

    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finished: SharedFlow<Unit> = _finished.asSharedFlow()

    fun start(minutes: Int, onFinish: () -> Unit) {
        job?.cancel()
        _minutesLeft.value = minutes
        job = scope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining--
                _minutesLeft.value = remaining.takeIf { it > 0 }
            }
            _minutesLeft.value = null
            onFinish()
            _finished.tryEmit(Unit)
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _minutesLeft.value = null
    }
}
