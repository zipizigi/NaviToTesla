package me.zipi.navitotesla

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import me.zipi.navitotesla.ui.MainScreen
import me.zipi.navitotesla.ui.components.AppAlertDialog
import me.zipi.navitotesla.ui.components.DialogAction
import me.zipi.navitotesla.ui.home.HomeViewModel
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import me.zipi.navitotesla.ui.update.UpdateDialogs
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.PreferencesUtil
import me.zipi.navitotesla.util.RelaunchNotifier

class MainActivity : AppCompatActivity() {
    private val homeViewModel: HomeViewModel by viewModels()

    // 화면이 그려지기 전에 온 요청도 남아 있어야 하므로 Channel 로 둠.
    private val goHome = Channel<Unit>(Channel.CONFLATED)
    private val goHomeRequests = goHome.receiveAsFlow()
    private var showPrefsReset by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NaviToTeslaTheme {
                MainScreen(goHomeRequests)
                UpdateDialogs()
                if (showPrefsReset) {
                    AppAlertDialog(
                        onDismiss = { showPrefsReset = false },
                        title = stringResource(R.string.dialogPrefsResetTitle),
                        message = stringResource(R.string.dialogPrefsResetMessage),
                        confirm = DialogAction(stringResource(R.string.dialogPrefsResetConfirm), ::resetPrefs),
                        dismiss = DialogAction(stringResource(R.string.later)) {},
                        cancelable = false,
                    )
                }
            }
        }
        RelaunchNotifier.cancel(this)
        receivedNotification(intent)
        lifecycleScope.launch {
            if (!PreferencesUtil.isAvailable()) showPrefsReset = true
        }
    }

    private fun resetPrefs() {
        lifecycleScope.launch {
            if (PreferencesUtil.reset(applicationContext)) {
                AnalysisUtil.log("prefs reset by user")
                AnalysisUtil.logEvent("prefs_reset", Bundle())
                recreate()
            } else {
                Toast.makeText(this@MainActivity, R.string.prefsResetFailed, Toast.LENGTH_LONG).show()
            }
        }
    }

    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        RelaunchNotifier.cancel(this)
        receivedNotification(intent)
    }

    /** 처리한 extra 는 지운다. 남겨두면 구성 변경으로 재생성될 때 다시 트리거된다. */
    private fun receivedNotification(intent: Intent) {
        val action = intent.getStringExtra("noti_action") ?: return
        intent.removeExtra("noti_action")
        AnalysisUtil.log("received notification: $action")
        when (action) {
            "requireAccessibility" -> {
                // 안내는 홈에서만 뜨므로 다른 탭에 있으면 홈으로 옮긴다.
                homeViewModel.requestAccessibilityPrompt()
                goHome.trySend(Unit)
            }
        }
    }
}
