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
import com.example.family.ContentPolicy
import com.example.family.FamilyActions
import com.example.family.PolicyContext
import com.example.family.PolicyDecision
import com.example.family.ReminderDay
import com.example.family.ProfileType
import com.example.family.parseClock
import com.example.companion.PrefsStore
import com.example.tvguide.ChannelRoute
import com.example.tvguide.TvGuide
import com.example.tvguide.TvGuideStore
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
class TvActionExecutor(
    private val context: Context,
    /** The current profile; the child profile's limits are applied to every action here. */
    private val policy: () -> PolicyContext = { PolicyContext.ADULT },
    private val family: FamilyActions? = null
) {
    private val TAG = "TvActionExecutor"
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    /** Default TV app and watch counts for the TV guide. */
    val guide = TvGuideStore(PrefsStore(context, "tv_guide"))

    /** Latest weather fetched by a [AssistantActionType.SHOW_WEATHER] action. */
    var lastWeather: WeatherInfo? = null
        private set

    suspend fun execute(action: AssistantAction, canStartActivities: Boolean): ActionOutcome =
        try {
            when (val decision = ContentPolicy.check(action, policy())) {
                is PolicyDecision.Deny -> fail(action, decision.message)
                is PolicyDecision.OnlyApps -> when {
                    !canStartActivities -> needsScreen(action)
                    action.type == AssistantActionType.CHANGE_CHANNEL -> openChannel(action, decision.packages)
                    else -> openApp(action, decision.packages)
                }
                PolicyDecision.KidsYouTube ->
                    if (!canStartActivities) needsScreen(action) else openKidsYouTube(action)
                PolicyDecision.Allow -> run(action, canStartActivities)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error executing action: ${action.type}", e)
            fail(action, "Үйлдлийг гүйцэтгэхэд алдаа гарлаа.")
        }

    private suspend fun run(action: AssistantAction, canStartActivities: Boolean): ActionOutcome {
        val f = family
        return when (action.type) {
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
                AssistantActionType.CHANGE_CHANNEL ->
                    if (!canStartActivities) needsScreen(action) else openChannel(action)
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
                AssistantActionType.SET_REMINDER -> {
                    val parts = action.parameter.split('|')
                    val day = ReminderDay.parse(parts.getOrNull(0))
                    val clock = parseClock(parts.getOrNull(1))
                    val channelId = parts.getOrNull(2)?.takeIf { TvGuide.channelById(it) != null }
                    when {
                        f == null -> fail(action, "Сануулга энд ажиллахгүй.")
                        day == null || clock == null -> fail(action, "Сануулгын цагийг ойлгосонгүй.")
                        else -> ok(action, f.addReminder(action.query, clock.first, clock.second, day, channelId))
                    }
                }
                AssistantActionType.SHOW_BRIEF ->
                    if (f == null) fail(action, "Өглөөний товч энд ажиллахгүй.") else ok(action, f.morningBrief())
                AssistantActionType.CLEAR_HISTORY ->
                    if (f == null) fail(action, "Түүх энд хадгалагддаггүй.") else ok(action, f.clearHistory())
            }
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

    /**
     * Opens the TV app (Voo, Look TV, MOTV.mn) for a channel. No deep link to a channel could be
     * confirmed for these apps, so the app opens and the user picks the channel there.
     */
    private fun openChannel(action: AssistantAction, onlyPackages: Set<String>? = null): ActionOutcome {
        val all = launchableApps()
        val apps = if (onlyPackages == null) all else all.filter { it.packageName in onlyPackages }
        val route = TvGuide.route(action.parameter, action.query.ifBlank { null }, TvGuide.installedProviders(apps), guide.preferredProviderId)
        if (route !is ChannelRoute.Open) {
            if (onlyPackages != null && route !is ChannelRoute.ChooseProvider && TvGuide.installedProviders(all).isNotEmpty()) {
                return fail(action, "ТВ-ийн аппыг хүүхдийн профайлд нээх зөвшөөрөлгүй. Эцэг эх нь \"Гэр бүл\" цэснээс зөвшөөрч болно.")
            }
            return fail(action, TvGuide.message(route))
        }
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(route.packageName) ?: pm.getLaunchIntentForPackage(route.packageName)
            ?: return fail(action, "${route.provider.name}-г нээж чадсангүй.")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (policy().type != ProfileType.CHILD) TvGuide.findChannel(action.parameter)?.let { guide.recordWatched(it.id) }
        return ok(action, TvGuide.message(route))
    }

    /** YouTube Kids instead of YouTube for the child profile; it cannot be told what to search for. */
    private fun openKidsYouTube(action: AssistantAction): ActionOutcome {
        val pm = context.packageManager
        for (pkg in ContentPolicy.KIDS_YOUTUBE_PACKAGES) {
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: continue
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return ok(action, "Хүүхдийн профайлд YouTube Kids-ийг нээлээ. \"${action.query}\"-г тэндээс хайгаарай.")
        }
        return fail(action, "Хүүхдийн профайлд энгийн YouTube нээхгүй. YouTube Kids суулгавал түүнийг нээж өгнө.")
    }

    private fun openApp(action: AssistantAction, onlyPackages: Set<String>? = null): ActionOutcome {
        val pm = context.packageManager
        val all = launchableApps()
        val apps = if (onlyPackages == null) all else all.filter { it.packageName in onlyPackages }
        if (onlyPackages != null && AppMatcher.match(action.parameter, apps) == AppMatch.NotFound &&
            AppMatcher.match(action.parameter, all) != AppMatch.NotFound
        ) {
            return fail(action, "Энэ аппыг хүүхдийн профайлд нээх зөвшөөрөлгүй. Эцэг эх нь \"Гэр бүл\" цэснээс зөвшөөрч болно.")
        }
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

    /** Apps that can be opened on this TV, for the child profile's allow list. */
    fun installedApps(): List<InstalledApp> = launchableApps().sortedBy { it.label.lowercase() }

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
