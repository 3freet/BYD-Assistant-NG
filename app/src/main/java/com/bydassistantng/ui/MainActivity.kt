package com.bydassistantng.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.bydassistantng.service.WheelKeyService
import com.bydassistantng.ui.about.AboutScreen
import com.bydassistantng.ui.home.HomeScreen
import com.bydassistantng.ui.onboarding.OnboardingScreen
import com.bydassistantng.ui.settings.AppLogScreen
import com.bydassistantng.ui.settings.CrashLogScreen
import com.bydassistantng.ui.settings.SettingsCategory
import com.bydassistantng.ui.settings.SettingsScreen
import com.bydassistantng.ui.settings.UpdatesScreen
import com.bydassistantng.ui.theme.AppTheme
import com.bydassistantng.util.AppLanguage
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.hasMicPermission
import dagger.hilt.android.AndroidEntryPoint

/** Set by [com.bydassistantng.service.WheelKeyService] when a button press finds the mic
 * permission revoked: the service can't show a permission dialog itself, so it opens this activity
 * to do it. */
const val EXTRA_REQUEST_MIC_PERMISSION = "EXTRA_REQUEST_MIC_PERMISSION"

/** Set by the "update available" notification, to open straight onto the Updates screen. */
const val EXTRA_OPEN_UPDATES = "EXTRA_OPEN_UPDATES"

/** Sent by another app to start a voice turn, as the mic button does. Only callers holding
 * the START_TURN permission can send it (see the activity alias in the manifest). */
const val ACTION_START_TURN = "com.bydassistantng.action.START_TURN"

private const val TAG = "MainActivity"

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    // Registered as a property so it exists before the activity reaches STARTED, as required.
    private val micPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_START_TURN) startTurnFromIntent()
    }

    private fun startTurnFromIntent() {
        if (!WheelKeyService.startTurnFromApp()) {
            // Without the accessibility service nothing can start a turn; the app's own screen says how to switch it on.
            AppLogger.log(TAG, "START_TURN ignored: the steering-wheel service is not running")
        }
    }

    // The app language (and, for Arabic, right-to-left layout) is applied to the whole activity here.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The window's layout direction comes from the *application* context, whose language was fixed when the
        // process started — so after a language switch it would keep the old direction. Say it outright.
        window.decorView.layoutDirection = TextUtils.getLayoutDirectionFromLocale(AppLanguage.locale(this))
        val openUpdates = intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)

        if (intent.getBooleanExtra(EXTRA_REQUEST_MIC_PERMISSION, false) && !hasMicPermission()) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (intent.action == ACTION_START_TURN) startTurnFromIntent()

        setContent {
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize().tapSound(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(openUpdates = openUpdates)
                }
            }
        }
    }
}

@Composable
private fun AppRoot(openUpdates: Boolean, viewModel: MainViewModel = hiltViewModel()) {
    val screen by viewModel.screen.collectAsState()
    val settingsCategory by viewModel.settingsCategory.collectAsState()
    // Where the Updates screen's back button leads: the Home banner and the notification open it from Home.
    var updatesFrom by rememberSaveable { mutableStateOf(Screen.SETTINGS) }
    var openedFromNotification by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openUpdates, screen) {
        if (openUpdates && !openedFromNotification && screen != null && screen != Screen.ONBOARDING && screen != Screen.SETUP_AGAIN) {
            openedFromNotification = true
            updatesFrom = Screen.HOME
            viewModel.navigateTo(Screen.UPDATES)
        }
    }

    // The system back button goes one step back, as the arrow on each screen does, instead of leaving the app.
    val backTarget = screen?.backTarget(updatesFrom)
    BackHandler(enabled = backTarget != null) { backTarget?.let { viewModel.navigateTo(it) } }

    when (screen) {
        null -> Box(modifier = Modifier.fillMaxSize()) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
        Screen.ONBOARDING -> OnboardingScreen(onFinished = { viewModel.onOnboardingFinished() })
        // Run again from Settings: it keeps what is left as it is, and goes back there.
        Screen.SETUP_AGAIN -> OnboardingScreen(
            again = true,
            onFinished = { viewModel.navigateTo(Screen.SETTINGS) },
            onClose = { viewModel.navigateTo(Screen.SETTINGS) },
        )
        Screen.HOME -> HomeScreen(
            onOpenSettings = { viewModel.navigateTo(Screen.SETTINGS) },
            onOpenUpdates = {
                updatesFrom = Screen.HOME
                viewModel.navigateTo(Screen.UPDATES)
            },
        )
        Screen.SETTINGS -> SettingsScreen(
            category = settingsCategory,
            onCategoryChange = viewModel::selectSettingsCategory,
            onBack = { viewModel.navigateTo(Screen.HOME) },
            onOpenUpdates = {
                updatesFrom = Screen.SETTINGS
                viewModel.navigateTo(Screen.UPDATES)
            },
            onOpenAbout = { viewModel.navigateTo(Screen.ABOUT) },
            onOpenAppLog = { viewModel.navigateTo(Screen.APP_LOG) },
            onOpenCrashLog = { viewModel.navigateTo(Screen.CRASH_LOG) },
            onRunSetup = { viewModel.navigateTo(Screen.SETUP_AGAIN) },
        )
        Screen.UPDATES -> UpdatesScreen(
            onBack = { viewModel.navigateTo(updatesFrom) },
            // The update channel and the automatic check are among the App settings.
            onOpenUpdateSettings = { viewModel.openSettings(SettingsCategory.APP) },
        )
        Screen.ABOUT -> AboutScreen(onBack = { viewModel.navigateTo(Screen.SETTINGS) })
        Screen.CRASH_LOG -> CrashLogScreen(onBack = { viewModel.navigateTo(Screen.SETTINGS) })
        Screen.APP_LOG -> AppLogScreen(onBack = { viewModel.navigateTo(Screen.SETTINGS) })
    }
}
