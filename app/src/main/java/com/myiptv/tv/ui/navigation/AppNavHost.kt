package com.myiptv.tv.ui.navigation

import androidx.activity.compose.ReportDrawn
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.myiptv.tv.ui.account.AccountInfoScreen
import com.myiptv.tv.ui.account.AccountsScreen
import com.myiptv.tv.ui.account.AddAccountScreen
import com.myiptv.tv.ui.components.RailDestination
import com.myiptv.tv.ui.group.GroupScreen
import com.myiptv.tv.ui.home.HomeScreen
import com.myiptv.tv.ui.player.PlayerScreen
import com.myiptv.tv.ui.search.SearchScreen
import com.myiptv.tv.ui.settings.FavoriteOrderScreen
import com.myiptv.tv.ui.settings.HiddenGroupsScreen
import com.myiptv.tv.ui.settings.HideRulesScreen
import com.myiptv.tv.ui.settings.SettingsNavigation
import com.myiptv.tv.ui.settings.SettingsScreen
import com.myiptv.tv.ui.theme.AppColors

@Composable
fun AppRoot(viewModel: MainViewModel = hiltViewModel()) {
    val start by viewModel.start.collectAsStateWithLifecycle()
    when (val s = start) {
        StartState.Loading -> Box(Modifier.fillMaxSize().background(AppColors.Background))
        is StartState.Ready -> {
            if (!s.hasAccount) ReportDrawn()
            AppNavHost(s)
        }
    }
}

@Composable
private fun AppNavHost(start: StartState.Ready) {
    val nav = rememberNavController()

    LaunchedEffect(Unit) {
        start.startGroup?.let { nav.navigate(Routes.group(it.type, it.remoteId)) }
    }

    NavHost(
        navController = nav,
        startDestination = if (start.hasAccount) Routes.HOME else Routes.WELCOME,
        modifier = Modifier.fillMaxSize().background(AppColors.Background),
        enterTransition = { fadeIn(tween(150)) },
        exitTransition = { fadeOut(tween(120)) },
    ) {
        composable(Routes.WELCOME) {
            AddAccountScreen(isFirstAccount = true, onDone = {
                nav.navigate(Routes.HOME) { popUpTo(Routes.WELCOME) { inclusive = true } }
            })
        }
        composable(Routes.ADD_ACCOUNT) {
            AddAccountScreen(isFirstAccount = false, onDone = {
                nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
            })
        }
        composable(Routes.HOME) {
            HomeScreen(
                onNavigate = { destination -> nav.openRail(destination) },
                onOpenGroup = { category -> nav.navigate(Routes.group(category.type, category.remoteId)) },
                onPlay = { item, context -> nav.navigate(Routes.player(item.id, context)) },
                onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) },
            )
        }
        composable(
            Routes.GROUP,
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                navArgument("remoteId") { type = NavType.StringType },
            ),
        ) {
            GroupScreen(onPlay = { item, context -> nav.navigate(Routes.player(item.id, context)) })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                navigation = SettingsNavigation(
                    onAccounts = { nav.navigate(Routes.ACCOUNTS) },
                    onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) },
                    onAccountInfo = { nav.navigate(Routes.ACCOUNT_INFO) },
                    onHiddenGroups = { nav.navigate(Routes.HIDDEN_GROUPS) },
                    onHideRules = { nav.navigate(Routes.HIDE_RULES) },
                    onFavoriteOrder = { nav.navigate(Routes.FAVORITE_ORDER) },
                ),
            )
        }
        composable(Routes.SEARCH) {
            SearchScreen(onOpenResult = { result ->
                nav.navigate(Routes.player(result.item.id, PlayContext.category(result.item.categoryRemoteId)))
            })
        }
        composable(
            Routes.PLAYER,
            arguments = listOf(
                navArgument("streamId") { type = NavType.LongType },
                navArgument("ctx") { type = NavType.StringType; defaultValue = PlayContext.SINGLE },
                navArgument("resume") { type = NavType.BoolType; defaultValue = false },
            ),
        ) {
            PlayerScreen(onExit = { nav.popBackStack() })
        }
        composable(
            Routes.EPISODE,
            arguments = listOf(
                navArgument("streamId") { type = NavType.LongType },
                navArgument("episodeId") { type = NavType.StringType },
                navArgument("ext") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
                navArgument("resume") { type = NavType.BoolType; defaultValue = false },
            ),
        ) {
            PlayerScreen(onExit = { nav.popBackStack() })
        }
        composable(Routes.ACCOUNT_INFO) { AccountInfoScreen() }
        composable(Routes.ACCOUNTS) { AccountsScreen(onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) }) }
        composable(Routes.HIDDEN_GROUPS) { HiddenGroupsScreen(onOpenRules = { nav.navigate(Routes.HIDE_RULES) }) }
        composable(Routes.HIDE_RULES) { HideRulesScreen() }
        composable(Routes.FAVORITE_ORDER) { FavoriteOrderScreen() }
    }
}

private fun NavHostController.openRail(destination: RailDestination) {
    when (destination) {
        RailDestination.LIVE -> Unit
        RailDestination.SETTINGS -> navigate(Routes.SETTINGS)
        RailDestination.SEARCH -> navigate(Routes.SEARCH)
        RailDestination.MOVIES, RailDestination.SERIES -> Unit
    }
}
