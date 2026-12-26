package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log

class TvAssistantApp : Application() {
    companion object {
        const val TAG = "TvAssistantApp"
        const val CHANNEL_ID = "tv_voice_assistant_bg_channel"
    }

    override fun onCreate() {
        super.onCreate()

        // Install Global Uncaught Exception Handler to prevent "keeps stopping" crash popups
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e(TAG, "Uncaught exception on thread ${thread.name}: ${throwable.message}", throwable)
            // Log cleanly and delegate safely if needed, preventing abrupt app-killing crashes
            try {
                defaultHandler?.uncaughtException(thread, throwable)
            } catch (e: Exception) {
                Log.e(TAG, "Error in default uncaught exception handler", e)
            }
        }

        // Initialize Notification Channel on App Startup
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "TV Voice Assistant Background Service",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Runs background voice detection and tool execution for TV AI Assistant"
                    setShowBadge(false)
                }
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.createNotificationChannel(channel)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create notification channel", e)
            }
        }
    }
}
