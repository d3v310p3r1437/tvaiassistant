package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.api.GeminiService
import com.example.data.model.AssistantActionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TvVoiceAssistantService : Service() {
    private val TAG = "TvVoiceService"
    private val CHANNEL_ID = "tv_voice_assistant_bg_channel"
    private val NOTIFICATION_ID = 1001

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var actionExecutor: TvActionExecutor
    private lateinit var ttsManager: TextToSpeechManager
    private lateinit var speechManager: SpeechManager

    companion object {
        const val ACTION_START_BACKGROUND_LISTENING = "com.example.action.START_BACKGROUND"
        const val ACTION_STOP_BACKGROUND_LISTENING = "com.example.action.STOP_BACKGROUND"
        const val ACTION_EXECUTE_VOICE_COMMAND = "com.example.action.EXECUTE_VOICE_COMMAND"
        const val EXTRA_VOICE_QUERY = "extra_voice_query"

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        private val _lastBackgroundAction = MutableStateFlow("")
        val lastBackgroundAction = _lastBackgroundAction.asStateFlow()
    }

    override fun onCreate() {
        super.onCreate()
        try {
            actionExecutor = TvActionExecutor(this)
            ttsManager = TextToSpeechManager(this)
            speechManager = SpeechManager(this)

            createNotificationChannel()

            speechManager.onResultListener = { recognizedText ->
                processBackgroundVoiceQuery(recognizedText)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during TvVoiceAssistantService onCreate", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.i(TAG, "onStartCommand received action: $action")

        try {
            when (action) {
                ACTION_STOP_BACKGROUND_LISTENING -> {
                    stopForegroundService()
                    return START_NOT_STICKY
                }
                ACTION_EXECUTE_VOICE_COMMAND -> {
                    startForegroundWithNotification()
                    val query = intent.getStringExtra(EXTRA_VOICE_QUERY).orEmpty()
                    if (query.isNotBlank()) {
                        processBackgroundVoiceQuery(query)
                    }
                }
                else -> {
                    startForegroundWithNotification()
                    _isRunning.value = true
                    speechManager.isContinuousListening = true
                    val hasMic = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        speechManager.startListening("mn-MN")
                    } else {
                        Log.w(TAG, "RECORD_AUDIO permission not granted; listening deferred.")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in onStartCommand safely caught", e)
            stopForegroundService()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        try {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("TV AI Туслах: Арын горим идэвхтэй")
                .setContentText("Дуут тушаал хүлээж байна (YouTube, Цаг агаар, Дууны түвшин, Суваг)")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .build()

            val hasMicPermission = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasMicPermission) {
                try {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } catch (se: Exception) {
                    Log.w(TAG, "Failed startForeground with microphone type (${se.message}), falling back.")
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to startForeground notification", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TV Voice Assistant Background Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Runs background voice detection and tool execution for TV AI Assistant"
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun processBackgroundVoiceQuery(userQuery: String) {
        serviceScope.launch {
            try {
                // 1. Fast path: check if local intent executes immediately without opening app
                val quickAction = GeminiService.parseQuickAction(userQuery)

                if (quickAction != null) {
                    val statusText = actionExecutor.executeAction(quickAction)
                    _lastBackgroundAction.value = statusText

                    // Speak verbal confirmation through TV speakers
                    ttsManager.speak(statusText)

                    withContext(Dispatchers.Main) {
                        Toast.makeText(applicationContext, "🎤 TV AI: $statusText", Toast.LENGTH_LONG).show()
                    }
                } else {
                    // Query Gemini AI (Gemini 4 Argon with High Thinking if complex)
                    val response = GeminiService.queryAssistant(userQuery)

                    response.action?.let { act ->
                        actionExecutor.executeAction(act)
                    }

                    _lastBackgroundAction.value = response.finalAnswer

                    // Speak the answer aloud to user
                    ttsManager.speak(response.finalAnswer)

                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            applicationContext,
                            "🎤 TV AI: ${response.finalAnswer.take(80)}...",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                // Keep continuous listening active in background
                if (_isRunning.value) {
                    speechManager.startListening("mn-MN")
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error executing background voice command", e)
                ttsManager.speak("Уучлаарай, тушаалыг биелүүлэхэд алдаа гарлаа.")
            }
        }
    }

    private fun stopForegroundService() {
        _isRunning.value = false
        speechManager.isContinuousListening = false
        speechManager.stopListening()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        speechManager.destroy()
        ttsManager.shutdown()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
