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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Episode
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.account.AccountInfoScreen
import com.myiptv.tv.ui.account.AccountsScreen
import com.myiptv.tv.ui.account.AddAccountScreen
import com.myiptv.tv.ui.catchup.CatchupScreen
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
import com.myiptv.tv.ui.update.UpdatePrompt
import com.myiptv.tv.ui.vod.MovieDetailScreen
import com.myiptv.tv.ui.vod.SeriesDetailScreen
import com.myiptv.tv.ui.vod.VodBrowseScreen

@Composable
fun AppRoot(viewModel: MainViewModel = hiltViewModel()) {
    val start by viewModel.start.collectAsStateWithLifecycle()
    when (val s = start) {
        StartState.Loading -> Box(Modifier.fillMaxSize().background(AppColors.Background))
        is StartState.Ready -> {
            if (!s.hasAccount) ReportDrawn()
            AppNavHost(s)
            if (s.hasAccount) UpdatePrompt()
        }
    }
}

@Composable
private fun AppNavHost(start: StartState.Ready) {
    val nav = rememberNavController()

    LaunchedEffect(Unit) {
        // Option « démarrer sur le premier groupe favori ».
        start.startGroup?.let { nav.navigate(Routes.group(it.type, it.remoteId)) }
    }

    val openItem: (StreamItem, String) -> Unit = { item, context ->
        when (item.type) {
            ContentType.LIVE -> nav.navigate(Routes.player(item.id, context))
            ContentType.VOD -> nav.navigate(Routes.movie(item.id))
            ContentType.SERIES -> nav.navigate(Routes.series(item.id))
        }
    }

    NavHost(
        navController = nav,
        startDestination = if (start.hasAccount) Routes.HOME else Routes.WELCOME,
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            // Touche « Recherche » de la télécommande (si présente) : recherche de l'onglet courant.
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Search && event.type == KeyEventType.KeyDown) {
                    nav.navigate(Routes.search(nav.currentSearchScope())) { launchSingleTop = true }
                    true
                } else {
                    false
                }
            },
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
                onPlay = openItem,
                onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) },
                onSearch = { nav.navigate(Routes.search(ContentType.LIVE)) { launchSingleTop = true } },
            )
        }
        composable(
            Routes.GROUP,
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                navArgument("remoteId") { type = NavType.StringType },
            ),
        ) {
            GroupScreen(onPlay = openItem, onOpenCatchup = { item -> nav.navigate(Routes.catchup(item.id)) })
        }
        composable(Routes.SEARCH, arguments = listOf(navArgument("scope") { type = NavType.StringType })) {
            SearchScreen(onOpenResult = { result ->
                openItem(result.item, PlayContext.category(result.item.categoryRemoteId))
            })
        }
        composable(Routes.BROWSE) {
            VodBrowseScreen(
                onNavigate = { destination -> nav.openRail(destination) },
                onOpenCategory = { category -> nav.navigate(Routes.group(category.type, category.remoteId)) },
                onSearch = { nav.navigate(Routes.search(ContentType.VOD)) { launchSingleTop = true } },
                onOpenItem = { item -> openItem(item, PlayContext.SINGLE) },
                onResumeMovie = { item -> nav.navigate(Routes.player(item.id, PlayContext.SINGLE, resume = true)) },
                onResumeEpisode = { series, episode -> nav.navigateToEpisode(series, episode, resume = true) },
            )
        }
        composable(Routes.MOVIE, arguments = listOf(navArgument("streamId") { type = NavType.LongType })) {
            MovieDetailScreen(onPlay = { item, resume -> nav.navigate(Routes.player(item.id, PlayContext.SINGLE, resume)) })
        }
        composable(Routes.SERIES, arguments = listOf(navArgument("streamId") { type = NavType.LongType })) {
            SeriesDetailScreen(onPlayEpisode = { item, episode, resume -> nav.navigateToEpisode(item, episode, resume) })
        }
        composable(
            Routes.PLAYER,
            arguments = listOf(
                navArgument("streamId") { type = NavType.LongType },
                navArgument("ctx") {
                    type = NavType.StringType
                    defaultValue = PlayContext.SINGLE
                },
                navArgument("resume") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("cs") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("cd") {
                    type = NavType.IntType
                    defaultValue = 0
                },
                navArgument("ct") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) {
            PlayerScreen(
                onExit = { nav.popBackStack() },
                onOpenCatchup = { streamId -> nav.navigate(Routes.catchup(streamId)) },
            )
        }
        composable(Routes.CATCHUP, arguments = listOf(navArgument("streamId") { type = NavType.LongType })) {
            CatchupScreen(onPlay = { channel, program ->
                nav.navigate(Routes.catchupPlayer(channel.id, program.serverStart, program.durationMinutes, program.title))
            })
        }
        composable(
            Routes.EPISODE,
            arguments = listOf(
                navArgument("streamId") { type = NavType.LongType },
                navArgument("episodeId") { type = NavType.StringType },
                navArgument("ext") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("title") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("resume") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) {
            PlayerScreen(onExit = { nav.popBackStack() })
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
        composable(Routes.ACCOUNT_INFO) { AccountInfoScreen() }
        composable(Routes.ACCOUNTS) { AccountsScreen(onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) }) }
        composable(Routes.HIDDEN_GROUPS) { HiddenGroupsScreen(onOpenRules = { nav.navigate(Routes.HIDE_RULES) }) }
        composable(Routes.HIDE_RULES) { HideRulesScreen() }
        composable(Routes.FAVORITE_ORDER) { FavoriteOrderScreen() }
    }
}

private fun NavHostController.navigateToEpisode(series: StreamItem, episode: Episode, resume: Boolean) {
    navigate(
        Routes.episode(
            seriesStreamId = series.id,
            episodeId = episode.id,
            ext = episode.containerExt,
            title = "${series.name} — S${episode.season} É${episode.number} : ${episode.title}",
            resume = resume,
        ),
    )
}

/** Onglet courant pour la touche Recherche : films et séries depuis leurs écrans, chaînes sinon. */
private fun NavHostController.currentSearchScope(): ContentType {
    val route = currentBackStackEntry?.destination?.route.orEmpty()
    val vodRoutes = listOf(Routes.BROWSE, Routes.MOVIE, Routes.SERIES, Routes.EPISODE)
    return when {
        route in vodRoutes -> ContentType.VOD
        route == Routes.GROUP && currentBackStackEntry?.arguments?.getString("type") != ContentType.LIVE.name -> ContentType.VOD
        route == Routes.SEARCH -> currentBackStackEntry?.arguments?.getString("scope")
            ?.let { name -> ContentType.values().firstOrNull { it.name == name } } ?: ContentType.LIVE
        else -> ContentType.LIVE
    }
}

/** Menu latéral : TV en direct (accueil), Films & Séries, Réglages. */
private fun NavHostController.openRail(destination: RailDestination) {
    when (destination) {
        RailDestination.LIVE -> {
            if (!popBackStack(Routes.HOME, inclusive = false)) navigate(Routes.HOME)
        }
        RailDestination.SETTINGS -> navigate(Routes.SETTINGS) { launchSingleTop = true }
        RailDestination.VOD -> navigate(Routes.BROWSE) {
            popUpTo(Routes.HOME)
            launchSingleTop = true
        }
    }
}
