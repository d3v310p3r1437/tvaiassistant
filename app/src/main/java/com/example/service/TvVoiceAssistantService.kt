package com.example.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.TvAssistantApp
import com.example.data.assistant.AssistantEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Hands-free listening while the user watches something else.
 *
 * Android only allows a microphone foreground service to start while the app's screen is open, so
 * this is started from the app (never at boot). It listens for one command, answers, waits until
 * the answer has been spoken, and only then listens again.
 */
class TvVoiceAssistantService : Service() {
    private val TAG = "TvVoiceService"
    private val NOTIFICATION_ID = 1001

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var actionExecutor: TvActionExecutor
    private lateinit var ttsManager: TextToSpeechManager
    private lateinit var speechManager: SpeechManager
    private lateinit var engine: AssistantEngine
    private var consecutiveMisses = 0

    companion object {
        const val ACTION_START_BACKGROUND_LISTENING = "com.example.action.START_BACKGROUND"
        const val ACTION_STOP_BACKGROUND_LISTENING = "com.example.action.STOP_BACKGROUND"

        private const val MAX_MISSES_BEFORE_PAUSE = 4

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        private val _lastBackgroundAction = MutableStateFlow("")
        val lastBackgroundAction = _lastBackgroundAction.asStateFlow()
    }

    override fun onCreate() {
        super.onCreate()
        // The child profile's limits apply in hands-free mode too (settings are re-read for each command).
        val family = com.example.family.FamilyManager(this)
        actionExecutor = TvActionExecutor(this, policy = {
            family.refresh()
            family.policy()
        })
        ttsManager = TextToSpeechManager(this, serviceScope)
        speechManager = SpeechManager(this, serviceScope) { ttsManager.isSpeaking.value }
        engine = AssistantEngine(this, isChild = { family.profile == com.example.family.ProfileType.CHILD }) { action, canStart ->
            actionExecutor.execute(action, canStart)
        }
        speechManager.preferGeminiTranscription =
            getSharedPreferences("tv_assistant_prefs", MODE_PRIVATE).getBoolean("prefer_gemini_transcription", false)
        speechManager.onResultListener = { text ->
            consecutiveMisses = 0
            process(text)
        }
        speechManager.onNoResultListener = {
            consecutiveMisses++
            if (consecutiveMisses >= MAX_MISSES_BEFORE_PAUSE) {
                Log.i(TAG, "No speech several times in a row; stopping background listening.")
                ttsManager.speak("Арын горимыг түр зогсоолоо. Дахин асаахдаа туслахын тохиргоог нээнэ үү.") {
                    stopListeningService()
                }
            } else {
                listenAgain(delayMs = 800L * consecutiveMisses)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_BACKGROUND_LISTENING -> {
                stopListeningService()
                return START_NOT_STICKY
            }
            else -> {
                val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (!hasMic || !startForegroundWithNotification()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                _isRunning.value = true
                consecutiveMisses = 0
                speechManager.startListening(currentLanguage())
            }
        }
        // Not sticky: after the system kills the service Android would not let the mic restart anyway.
        return START_NOT_STICKY
    }

    private fun currentLanguage(): String =
        getSharedPreferences("tv_assistant_prefs", MODE_PRIVATE).getString("speech_language", "mn-MN") ?: "mn-MN"

    private fun startForegroundWithNotification(): Boolean {
        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, TvAssistantApp.CHANNEL_ID)
            .setContentTitle("ТВ туслах сонсож байна")
            .setContentText("Микрофон асаалттай. Зогсоохдоо туслахын тохиргоог нээнэ үү.")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            // Android 14+ refuses this when the app's screen is not open.
            Log.e(TAG, "Could not start the microphone foreground service", e)
            false
        }
    }

    private fun process(userQuery: String) {
        serviceScope.launch {
            val response = try {
                engine.process(userQuery, forceDeep = false, canStartActivities = TvAssistantApp.isUiVisible)
            } catch (e: Exception) {
                Log.e(TAG, "Error executing background voice command", e)
                null
            }
            val answer = response?.finalAnswer ?: "Уучлаарай, тушаалыг биелүүлж чадсангүй."
            _lastBackgroundAction.value = answer
            // Listen again only after the answer has been spoken.
            ttsManager.speak(answer) { listenAgain(delayMs = 300L) }
        }
    }

    private fun listenAgain(delayMs: Long) {
        mainHandler.postDelayed({
            if (_isRunning.value && !ttsManager.isSpeaking.value) {
                speechManager.startListening(currentLanguage())
            }
        }, delayMs)
    }

    private fun stopListeningService() {
        _isRunning.value = false
        mainHandler.removeCallbacksAndMessages(null)
        speechManager.stopListening()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        mainHandler.removeCallbacksAndMessages(null)
        speechManager.destroy()
        ttsManager.shutdown()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
