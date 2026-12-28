package com.lexilight.app.feature.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.feature.auth.AuthViewModel
import com.lexilight.app.feature.auth.AuthScreen
import com.lexilight.app.feature.dictionary.WordDetailScreen
import com.lexilight.app.feature.favorites.FavoritesScreen
import com.lexilight.app.feature.home.HomeScreen
import com.lexilight.app.feature.library.LibraryScreen
import com.lexilight.app.feature.reading.ReadingScreen
import com.lexilight.app.feature.settings.SettingsScreen
import com.lexilight.app.feature.study.StudyScreen
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import com.lexilight.app.ui.icons.LexiIcons

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "首页", LexiIcons.Home),
    Tab("library", "词库", LexiIcons.LibraryBook),
    Tab("favorites", "收藏", LexiIcons.StarFilled),
    Tab("reading", "阅读", LexiIcons.Reader),
    Tab("settings", "我的", LexiIcons.User)
)

@Composable
fun AppNav(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    fontScale: Float = com.lexilight.app.theme.DEFAULT_FONT_SCALE,
    onFontScaleChange: (Float) -> Unit = {}
) {
    val session by SupabaseModule.sessionStore.sessionFlow.collectAsState(null)
    val remoteConfig by RemoteConfigManager.config.collectAsState()
    val authVm: AuthViewModel = viewModel()
    val c = LexiColor
    // 底部 Tab 显隐与文案由远程配置热更新控制，默认全部显示
    val tabs = TABS.filter {
        when (it.route) {
            "reading" -> remoteConfig.enabled("reading_tab")
            "favorites" -> remoteConfig.enabled("favorites_tab")
            else -> true
        }
    }

    // 登录态就绪（含冷启动恢复会话、token 刷新后重入）自动触发一次增量同步
    val uid = session?.userId
    LaunchedEffect(uid) {
        if (!uid.isNullOrBlank()) SupabaseModule.syncManager.syncAuto()
    }

    if (session == null) {
        AuthScreen(onAuthenticated = { })
        return
    }

    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val showBar = tabs.any { tab -> current?.hierarchy?.any { it.route == tab.route } == true }

    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.weight(1f)
        ) {
            composable("home") {
                HomeScreen(
                    onStartStudy = { nav.navigate("study") },
                    onOpenWord = { id -> nav.navigate("word_detail/$id") }
                )
            }
            composable("library") { LibraryScreen(onStartStudy = { nav.navigate("study") }) }
            composable("favorites") {
                FavoritesScreen(
                    onOpenWord = { id -> nav.navigate("word_detail/$id") },
                    onStartStudy = { nav.navigate("study") }
                )
            }
            composable("reading") { ReadingScreen() }
            composable("settings") {
                SettingsScreen(
                    darkTheme = darkTheme,
                    onToggleTheme = onToggleTheme,
                    fontScale = fontScale,
                    onFontScaleChange = onFontScaleChange,
                    onLogout = {
                        authVm.signOut()
                        nav.navigate("home") { popUpTo("home") { inclusive = true } }
                    }
                )
            }
            composable("study") { StudyScreen(onBack = { nav.popBackStack() }) }
            composable("word_detail/{wordId}") { entry ->
                WordDetailScreen(
                    wordId = entry.arguments?.getString("wordId").orEmpty(),
                    onBack = { nav.popBackStack() }
                )
            }
        }
        if (showBar) {
            NavigationBar(
                containerColor = c.bgSurface,
                contentColor = c.textSecondary,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = 76.dp)
            ) {
                tabs.forEach { tab ->
                    val selected = current?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.navigate(tab.route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } },
                        icon = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (selected) {
                                    Spacer(Modifier.height(2.dp))
                                    Icon(tab.icon, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(24.dp))
                                } else {
                                    Icon(tab.icon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(24.dp))
                                }
                            }
                        },
                        label = { Text(remoteConfig.label(tab.route, tab.label), style = MaterialTheme.typography.labelMedium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = c.brandPrimary,
                            selectedTextColor = c.brandPrimary,
                            unselectedIconColor = c.textSecondary,
                            unselectedTextColor = c.textSecondary,
                            indicatorColor = c.brandPrimarySoft
                        )
                    )
                }
            }
        }
    }
}
