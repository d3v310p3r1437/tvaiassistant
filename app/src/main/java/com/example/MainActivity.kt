package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.service.HomeScreenChannel
import com.example.ui.TvAssistantViewModel
import com.example.ui.screens.TvMainScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.TvBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: TvAssistantViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleListenIntent(intent)
        enableEdgeToEdge()

        lifecycleScope.launch(Dispatchers.IO) { HomeScreenChannel.publishIfNeeded(applicationContext) }

        setContent {
            MyApplicationTheme {
                // Request Audio Recording permission if needed
                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (isGranted && pendingListen) {
                        pendingListen = false
                        viewModel.startListening()
                    }
                }

                LaunchedEffect(Unit) {
                    val status = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    )
                    if (status != PackageManager.PERMISSION_GRANTED) {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (pendingListen) {
                        pendingListen = false
                        viewModel.startListening()
                    }
                }

                // Reminders show as notifications only with this permission (Android 13+).
                val notificationLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { viewModel.notificationPermissionAsked() }
                val wantsNotifications by viewModel.notificationPermissionWanted.collectAsState()
                LaunchedEffect(wantsNotifications) {
                    if (!wantsNotifications) return@LaunchedEffect
                    if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.notificationPermissionAsked()
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = TvBackground
                ) {
                    TvMainScreen(viewModel = viewModel)
                }
            }
        }
    }

    /** True when the activity was opened from the home screen "Ярих" card. */
    private var pendingListen = false

    private fun handleListenIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != HomeScreenChannel.LISTEN_SCHEME) return
        when (data.host) {
            HomeScreenChannel.LISTEN_HOST -> pendingListen = true
            // A channel card on the home screen or a show reminder: open that channel's TV app.
            HomeScreenChannel.WATCH_HOST -> data.getQueryParameter("channel")?.let { pendingWatch = it }
            // Debug builds only: tvassistant://open?tab=FAMILY&profile=CHILD&prompt=... lets the
            // emulator job in CI open each screen for its screenshots.
            "open" -> if (BuildConfig.DEBUG) viewModel.openForScreenshot(
                tab = data.getQueryParameter("tab"),
                profile = data.getQueryParameter("profile"),
                prompt = data.getQueryParameter("prompt")
            )
        }
    }

    /** Opens the TV app once the screen is visible (an activity can only be started from the foreground). */
    private var pendingWatch: String? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleListenIntent(intent)
        if (pendingListen && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingListen = false
            viewModel.startListening()
        }
    }

    override fun onStart() {
        super.onStart()
        TvAssistantApp.isUiVisible = true
        viewModel.isScreenVisible = true
        // Phones can reach the TV only while the assistant is on screen.
        viewModel.startCompanion()
        viewModel.onScreenShown()
    }

    override fun onResume() {
        super.onResume()
        pendingWatch?.let {
            pendingWatch = null
            viewModel.watchChannel(it)
        }
    }

    override fun onStop() {
        TvAssistantApp.isUiVisible = false
        viewModel.isScreenVisible = false
        viewModel.stopCompanion()
        // The live conversation streams the microphone; it never keeps running behind other apps.
        if (viewModel.live.isActive) viewModel.stopListening()
        super.onStop()
    }

    /**
     * Intercept Android TV Remote Control special hardware buttons
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        try {
            when (keyCode) {
                KeyEvent.KEYCODE_SEARCH,
                KeyEvent.KEYCODE_VOICE_ASSIST -> {
                    viewModel.startListening()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    // Ignored in the child profile once its time is up (the view model checks).
                    viewModel.adjustVolume(5)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    viewModel.adjustVolume(-5)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_MUTE -> {
                    viewModel.toggleMute()
                    return true
                }
            }
        } catch (_: Exception) {}
        return super.onKeyDown(keyCode, event)
    }
}
