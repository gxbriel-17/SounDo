package com.gxbriel.soundo

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.gxbriel.soundo.permissions.PermissionActionViewModel
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.tracing.trace
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.backend.SharedUrlParser
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val permissionActionViewModel: PermissionActionViewModel by viewModels()
    private var pendingSharedUrl by androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onStart() {
        super.onStart()
        trace("SounDo:MainOnStartConnect") {
            StartupCoordinator.connectForWarmStart(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        trace("SounDo:MainOnCreate") {
            installSplashScreen()
            super.onCreate(savedInstanceState)
            enableEdgeToEdge()
            consumeSharedText(intent)
            lifecycleScope.launch { SettingsRepository.initializeLanguage(this@MainActivity) }
            trace("SounDo:MainSetContent") {
                setContent {
                    SoundoAppRoot(
                        permissionActionViewModel = permissionActionViewModel,
                        incomingSharedUrl = pendingSharedUrl,
                        onIncomingSharedUrlConsumed = { pendingSharedUrl = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeSharedText(intent)
    }

    private fun consumeSharedText(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val sharedUrl = SharedUrlParser.firstSupportedUrl(sharedText) ?: return
        pendingSharedUrl = sharedUrl
        intent.removeExtra(Intent.EXTRA_TEXT)
    }
}
