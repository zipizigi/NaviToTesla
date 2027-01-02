package me.zipi.navitotesla.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.Flow
import me.zipi.navitotesla.R
import me.zipi.navitotesla.ui.favorite.FavoriteScreen
import me.zipi.navitotesla.ui.home.HomeScreen
import me.zipi.navitotesla.ui.setting.SettingScreen

private enum class Tab(
    val route: String,
    @param:StringRes val title: Int,
    @param:DrawableRes val icon: Int,
) {
    Home("home", R.string.title_home, R.drawable.ic_home_black_24dp),
    Favorite("favorite", R.string.title_favorite, R.drawable.ic_baseline_favorite_24),
    Setting("setting", R.string.title_setting, R.drawable.ic_baseline_settings_24),
}

/** 탭 3개와 하단 내비게이션. [goHome] 에 값이 오면 홈 탭으로 옮김. */
@Composable
fun MainScreen(goHome: Flow<Unit>) {
    val navController = rememberNavController()
    LaunchedEffect(navController) { goHome.collect { navController.switchTab(Tab.Home) } }
    val entry by navController.currentBackStackEntryAsState()
    val current = entry?.destination?.route

    Scaffold(
        bottomBar = { BottomTabs(current) { navController.switchTab(it) } },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Home.route,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn(tween(TAB_FADE_MS)) },
            exitTransition = { fadeOut(tween(TAB_FADE_MS)) },
        ) {
            composable(Tab.Home.route) { HomeScreen() }
            composable(Tab.Favorite.route) { FavoriteScreen() }
            composable(Tab.Setting.route) { SettingScreen() }
        }
    }
}

private const val TAB_FADE_MS = 150

/**
 * 직접 그리는 하단 탭
 * (높이 80dp, 표시 막대 64×32dp, 항목 최대 폭 168dp 로 넓은 화면에서는 가운데로 모임).
 */
@Composable
private fun BottomTabs(
    currentRoute: String?,
    onSelect: (Tab) -> Unit,
) {
    NavigationBar {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = currentRoute == tab.route,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.title)) },
            )
        }
    }
}

private fun NavHostController.switchTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
