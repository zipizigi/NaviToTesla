package me.zipi.navitotesla

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.NavigationUI.setupWithNavController
import kotlinx.coroutines.launch
import me.zipi.navitotesla.databinding.ActivityMainBinding
import me.zipi.navitotesla.ui.home.HomeFragment
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.PreferencesUtil
import me.zipi.navitotesla.util.RelaunchNotifier
import me.zipi.navitotesla.util.UpdateChannel

class MainActivity : AppCompatActivity() {
    private var navController: NavController? = null
    private var prefsResetDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsets(binding)

        val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment_activity_main) as NavHostFragment
        val controller = navHostFragment.navController
        navController = controller
        setupWithNavController(binding.navView, controller)
        RelaunchNotifier.cancel(this)
        receivedNotification(intent)
        lifecycleScope.launch {
            if (!PreferencesUtil.isAvailable()) {
                withStarted { showPrefsResetDialog() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        UpdateChannel.resumePendingUpdate(this)
    }

    override fun onDestroy() {
        prefsResetDialog?.dismiss()
        prefsResetDialog = null
        super.onDestroy()
    }

    private fun showPrefsResetDialog() {
        prefsResetDialog =
            AlertDialog
                .Builder(this)
                .setTitle(R.string.dialogPrefsResetTitle)
                .setMessage(R.string.dialogPrefsResetMessage)
                .setCancelable(false)
                .setPositiveButton(R.string.dialogPrefsResetConfirm) { _, _ -> resetPrefs() }
                .setNegativeButton(R.string.later) { _, _ -> }
                .show()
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

    // edge-to-edge: 콘텐츠는 상태바 아래, BottomNav 는 네비바 위로 두어 현재 룩을 유지한다.
    private fun applyWindowInsets(binding: ActivityMainBinding) {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.navHostFragmentActivityMain.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            binding.navView.updatePadding(left = bars.left, right = bars.right, bottom = bars.bottom)
            insets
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
                HomeFragment.nextAction = action
                moveToHome()
            }
        }
    }

    /** 안내는 홈에서만 뜨므로 다른 탭에 있으면 홈으로 옮긴다. */
    private fun moveToHome() {
        val controller = navController ?: return
        if (controller.currentDestination?.id == R.id.navigation_home) {
            return
        }
        controller.navigate(
            R.id.navigation_home,
            null,
            NavOptions
                .Builder()
                .setLaunchSingleTop(true)
                .setPopUpTo(R.id.navigation_home, false)
                .build(),
        )
    }
}
