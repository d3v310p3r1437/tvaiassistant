package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

class TvBootReceiver : BroadcastReceiver() {
    private val TAG = "TvBootReceiver"

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        Log.d(TAG, "TV Boot event received: $action")

        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            // Check user preferences if auto-start on boot is enabled (default is true)
            val prefs = context.getSharedPreferences("tv_assistant_prefs", Context.MODE_PRIVATE)
            val autoStartEnabled = prefs.getBoolean("auto_start_on_boot", true)

            if (autoStartEnabled) {
                Log.i(TAG, "Auto-launching TV Voice Assistant on TV wake / boot...")
                try {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    }
                    if (launchIntent != null) {
                        context.startActivity(launchIntent)
                        Log.i(TAG, "TV Voice Assistant screen launched successfully on boot.")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to launch TV Voice Assistant on boot", e)
                }
            } else {
                Log.d(TAG, "Auto-start on boot is disabled by user in settings.")
            }
        }
    }
}
