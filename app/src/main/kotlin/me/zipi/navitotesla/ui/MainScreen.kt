package me.zipi.navitotesla.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        ) {
            val itemWidth = minOf(maxWidth / Tab.entries.size, 168.dp)
            Row(modifier = Modifier.fillMaxWidth().height(80.dp).selectableGroup(), horizontalArrangement = Arrangement.Center) {
                Tab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier =
                            Modifier
                                .width(itemWidth)
                                .fillMaxHeight()
                                .selectable(
                                    selected = selected,
                                    interactionSource = interaction,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onSelect(tab) },
                                ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier =
                                Modifier
                                    .size(width = 64.dp, height = 32.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                    .indication(interaction, ripple()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(tab.icon),
                                contentDescription = null,
                                tint =
                                    if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(tab.title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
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
