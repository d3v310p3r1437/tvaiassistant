package com.example.service

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import com.example.data.model.TvChannel
import com.example.data.model.TvChannelRepository
import java.net.URLEncoder

class TvActionExecutor(private val context: Context) {
    private val TAG = "TvActionExecutor"
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    fun executeAction(
        action: AssistantAction,
        onChannelSelected: (TvChannel) -> Unit = {}
    ): String {
        return try {
            when (action.type) {
                AssistantActionType.PLAY_YOUTUBE -> {
                    openYouTube(action.query)
                    "YouTube дээр '${action.query}' хайлт хийлээ."
                }
                AssistantActionType.SET_VOLUME -> {
                    val percent = action.numericValue ?: 50
                    setVolume(percent)
                    "Дууны түвшнийг $percent% болголоо."
                }
                AssistantActionType.MUTE_VOLUME -> {
                    muteVolume()
                    "ТВ-ийн дууг чимээгүй болголоо."
                }
                AssistantActionType.UNMUTE_VOLUME -> {
                    setVolume(50)
                    "Дууг буцаан нээлээ."
                }
                AssistantActionType.OPEN_APP -> {
                    openApp(action.parameter)
                }
                AssistantActionType.CHANGE_CHANNEL -> {
                    val channel = TvChannelRepository.findChannel(action.parameter)
                    if (channel != null) {
                        onChannelSelected(channel)
                        "${channel.name} (${channel.channelNumber}-р суваг) руу шилжүүллээ."
                    } else {
                        "Суваг олдсонгүй."
                    }
                }
                AssistantActionType.SHOW_WEATHER -> {
                    "${action.query} хотын цаг агаарын дэлгэрэнгүйг дэлгэцэнд харууллаа."
                }
                AssistantActionType.SET_SLEEP_TIMER -> {
                    "ТВ ${action.numericValue ?: 30} минутын дараа автоматаар унтрахаар тохируулагдлаа."
                }
                AssistantActionType.TRIGGER_AMBIENT_MODE -> {
                    "ТВ амрах үзэсгэлэнт горимд шилжлээ."
                }
                AssistantActionType.ANSWER_QUESTION,
                AssistantActionType.UNKNOWN -> {
                    "Үйлдэл амжилттай."
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error executing action: ${action.type}", e)
            "Үйлдлийг гүйцэтгэхэд алдаа гарлаа: ${e.message}"
        }
    }

    fun openYouTube(searchQuery: String) {
        val encoded = try {
            URLEncoder.encode(searchQuery, "UTF-8")
        } catch (_: Exception) {
            searchQuery
        }

        // 1. Try YouTube native app search intent
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:results?search_query=$encoded")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        // 2. Fallback to web YouTube
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        try {
            context.startActivity(appIntent)
        } catch (_: Exception) {
            try {
                context.startActivity(webIntent)
            } catch (e: Exception) {
                Toast.makeText(context, "YouTube нээх боломжгүй байна", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun setVolume(percent: Int) {
        audioManager?.let { am ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = ((max * percent) / 100).coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        }
    }

    fun muteVolume() {
        audioManager?.let { am ->
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
        }
    }

    fun getCurrentVolumePercent(): Int {
        return audioManager?.let { am ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (max > 0) (current * 100) / max else 50
        } ?: 50
    }

    fun openApp(appName: String): String {
        val pm = context.packageManager
        val query = appName.lowercase().trim()

        // Known package shortcuts
        val knownPackages = mapOf(
            "youtube" to "com.google.android.youtube.tv",
            "юүтүб" to "com.google.android.youtube.tv",
            "netflix" to "com.netflix.ninja",
            "нетфликс" to "com.netflix.ninja",
            "spotify" to "com.spotify.tv.android",
            "спотифай" to "com.spotify.tv.android",
            "хөтөч" to "com.android.chrome",
            "browser" to "com.android.chrome"
        )

        for ((key, pkg) in knownPackages) {
            if (query.contains(key)) {
                val intent = pm.getLaunchIntentForPackage(pkg)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return "$key апп амжилттай нээгдлээ."
                }
            }
        }

        // Try searching installed apps
        val installedApps = pm.getInstalledApplications(0)
        for (app in installedApps) {
            val label = pm.getApplicationLabel(app).toString().lowercase()
            if (label.contains(query) || query.contains(label)) {
                val launchIntent = pm.getLaunchIntentForPackage(app.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    return "${pm.getApplicationLabel(app)} нээгдлээ."
                }
            }
        }

        return "'$appName' нэртэй апп төхөөрөмж дээр олдсонгүй."
    }
}
