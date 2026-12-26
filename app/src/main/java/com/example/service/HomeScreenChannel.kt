package com.example.service

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import com.example.R

/**
 * Adds a "ТВ туслах" row to the Android TV home screen with one "Ярих" card. Selecting the card
 * opens the assistant and starts listening.
 *
 * This replaces the old start-at-boot behaviour, which Android 10+ blocks: the app no longer opens
 * itself or turns the microphone on when the TV starts; the user picks the card when they want it.
 * Launchers that do not show app rows (some Google TV builds) simply ignore it.
 */
object HomeScreenChannel {
    private const val TAG = "HomeScreenChannel"
    private const val PREFS = "tv_assistant_prefs"
    private const val KEY_CHANNEL_ID = "home_channel_id"

    const val LISTEN_SCHEME = "tvassistant"
    const val LISTEN_HOST = "listen"
    val listenUri: Uri = Uri.parse("$LISTEN_SCHEME://$LISTEN_HOST")

    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /** Publishes the row once. Call from a background thread. */
    fun publishIfNeeded(context: Context) {
        if (!isSupported(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        try {
            val helper = PreviewChannelHelper(context)
            val savedId = prefs.getLong(KEY_CHANNEL_ID, -1L)
            if (savedId != -1L && helper.getPreviewChannel(savedId) != null) return

            val logo = Uri.parse("android.resource://${context.packageName}/${R.drawable.tv_assistant_icon}")
            val channel = PreviewChannel.Builder()
                .setDisplayName("ТВ туслах")
                .setDescription("Дуут туслахыг нээж ярих")
                .setAppLinkIntentUri(listenUri)
                .setLogo(logo)
                .build()
            val channelId = helper.publishDefaultChannel(channel)

            val program = PreviewProgram.Builder()
                .setChannelId(channelId)
                .setType(TvContractCompat.PreviewPrograms.TYPE_CLIP)
                .setTitle("Ярих")
                .setDescription("Туслахыг нээгээд шууд сонсож эхэлнэ")
                .setPosterArtUri(logo)
                .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_1_1)
                .setIntentUri(listenUri)
                .build()
            helper.publishPreviewProgram(program)

            prefs.edit().putLong(KEY_CHANNEL_ID, channelId).apply()
            Log.i(TAG, "Home screen channel published: $channelId")
        } catch (e: Exception) {
            // Some launchers have no TV provider; the app works the same without the row.
            Log.w(TAG, "Could not publish the home screen channel", e)
        }
    }
}
