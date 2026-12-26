package com.example

import android.Manifest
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
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.ui.TvAssistantViewModel
import com.example.ui.screens.TvMainScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.TvBackground

class MainActivity : ComponentActivity() {

    private val viewModel: TvAssistantViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                // Request Audio Recording permission if needed
                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (isGranted) {
                        // Permission granted
                    }
                }

                LaunchedEffect(Unit) {
                    val status = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    )
                    if (status != PackageManager.PERMISSION_GRANTED) {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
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
                    viewModel.adjustVolume(5)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    viewModel.adjustVolume(-5)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_MUTE,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    viewModel.toggleMute()
                    return true
                }
            }
        } catch (_: Exception) {}
        return super.onKeyDown(keyCode, event)
    }
}
