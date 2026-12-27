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
import com.example.tvguide.TvChannel

/**
 * Adds a "Цуурай" row to the Android TV home screen with one "Ярих" card. Selecting the card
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
    private const val KEY_CHANNEL_PROGRAMS = "home_channel_programs"

    const val LISTEN_SCHEME = "tvassistant"
    const val LISTEN_HOST = "listen"
    val listenUri: Uri = Uri.parse("$LISTEN_SCHEME://$LISTEN_HOST")
    const val WATCH_HOST = "watch"

    /** tvassistant://watch?channel=mnb opens the assistant, which opens the TV app for that channel. */
    fun watchUri(channelId: String): Uri =
        Uri.Builder().scheme(LISTEN_SCHEME).authority(WATCH_HOST).appendQueryParameter("channel", channelId).build()

    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /**
     * Puts one card per favourite TV channel after "Ярих" on the row, replacing the old cards.
     * Selecting a card opens the assistant, which opens the channel's TV app. Call from a background thread.
     */
    fun syncChannels(context: Context, channels: List<TvChannel>) {
        if (!isSupported(context)) return
        publishIfNeeded(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val channelId = prefs.getLong(KEY_CHANNEL_ID, -1L).takeIf { it != -1L } ?: return
        try {
            val helper = PreviewChannelHelper(context)
            prefs.getString(KEY_CHANNEL_PROGRAMS, null)?.split(",")?.mapNotNull { it.toLongOrNull() }?.forEach {
                runCatching { helper.deletePreviewProgram(it) }
            }
            val logo = Uri.parse("android.resource://${context.packageName}/${R.drawable.tsuurai_channel_logo}")
            val ids = channels.mapIndexed { index, channel ->
                helper.publishPreviewProgram(
                    PreviewProgram.Builder()
                        .setChannelId(channelId)
                        .setType(TvContractCompat.PreviewPrograms.TYPE_CHANNEL)
                        .setTitle(channel.name)
                        .setDescription("ТВ аппаар нээх (Voo, Look TV, MOTV.mn)")
                        .setPosterArtUri(logo)
                        .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_1_1)
                        .setIntentUri(watchUri(channel.id))
                        .setWeight(channels.size - index)
                        .build()
                )
            }
            prefs.edit().putString(KEY_CHANNEL_PROGRAMS, ids.joinToString(",")).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Could not update the channel cards", e)
        }
    }

    /** Publishes the row once. Call from a background thread. */
    fun publishIfNeeded(context: Context) {
        if (!isSupported(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        try {
            val helper = PreviewChannelHelper(context)
            val savedId = prefs.getLong(KEY_CHANNEL_ID, -1L)
            if (savedId != -1L && helper.getPreviewChannel(savedId) != null) return

            val logo = Uri.parse("android.resource://${context.packageName}/${R.drawable.tsuurai_channel_logo}")
            val channel = PreviewChannel.Builder()
                .setDisplayName("Цуурай")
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
