package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp

class TvAssistantApp : Application() {
    companion object {
        const val TAG = "TvAssistantApp"
        const val CHANNEL_ID = "tv_voice_assistant_bg_channel"

        /** True while the assistant's screen is in the foreground. */
        @Volatile
        var isUiVisible: Boolean = false
    }

    override fun onCreate() {
        super.onCreate()
        initFirebase()
        createNotificationChannel()
    }

    /**
     * Firebase is optional at build time: without google-services.json the app still runs, and the
     * assistant says plainly that AI is not set up instead of pretending to answer.
     */
    private fun initFirebase() {
        try {
            if (FirebaseApp.getApps(this).isEmpty()) FirebaseApp.initializeApp(this)
            if (FirebaseApp.getApps(this).isNotEmpty()) {
                AppCheckSetup.install()
                Log.i(TAG, "Firebase ready, App Check provider: ${AppCheckSetup.PROVIDER}")
            } else {
                Log.w(TAG, "google-services.json is missing; Gemini is disabled in this build.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Firebase setup failed; Gemini is disabled.", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "ТВ туслахын микрофон", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Арын горимд микрофон асаалттай үед харагдана"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }
}
