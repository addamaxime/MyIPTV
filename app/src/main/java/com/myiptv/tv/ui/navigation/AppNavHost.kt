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
import androidx.lifecycle.Lifecycle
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
import com.myiptv.tv.ui.group.GroupScreen
import com.myiptv.tv.ui.home.HomeScreen
import com.myiptv.tv.ui.player.PlayerScreen
import com.myiptv.tv.ui.search.SearchScreen
import com.myiptv.tv.ui.settings.FavoriteOrderScreen
import com.myiptv.tv.ui.settings.HiddenGroupsScreen
import com.myiptv.tv.ui.settings.HideRulesScreen
import com.myiptv.tv.ui.settings.SettingsNavigation
import com.myiptv.tv.ui.settings.SettingsScreen
import com.myiptv.tv.ui.start.StartScreen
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
            // Toujours présent : le premier compte peut être ajouté pendant cette session, puis une mise à
            // jour demandée depuis les réglages. Seule la vérification au démarrage exige un compte.
            UpdatePrompt(checkOnStart = s.hasAccount)
        }
    }
}

@Composable
private fun AppNavHost(start: StartState.Ready) {
    val nav = rememberNavController()
    // Boutons « Retour » : un second appui pendant la transition est ignoré, sinon il dépilerait deux écrans.
    val back: () -> Unit = {
        if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) nav.popBackStack()
    }

    LaunchedEffect(Unit) {
        // Option « démarrer sur le premier groupe favori » : on empile aussi l'écran de sa section,
        // pour que Retour remonte groupe → section → accueil.
        start.startGroup?.let { group ->
            nav.navigate(if (group.type == ContentType.LIVE) Routes.HOME else Routes.BROWSE)
            nav.navigate(Routes.group(group.type, group.remoteId))
        }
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
        startDestination = if (start.hasAccount) Routes.START else Routes.WELCOME,
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            // Touche « Recherche » de la télécommande (si présente) : recherche de la section courante.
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
                nav.navigate(Routes.START) { popUpTo(Routes.WELCOME) { inclusive = true } }
            })
        }
        composable(Routes.ADD_ACCOUNT) {
            AddAccountScreen(isFirstAccount = false, onBack = back, onDone = {
                nav.navigate(Routes.START) { popUpTo(Routes.START) { inclusive = true } }
            })
        }
        composable(Routes.START) {
            StartScreen(
                onOpenLive = { nav.navigate(Routes.HOME) { launchSingleTop = true } },
                onOpenVod = { nav.navigate(Routes.BROWSE) { launchSingleTop = true } },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                onBack = back,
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
            GroupScreen(
                onBack = back,
                onPlay = openItem,
                onOpenCatchup = { item -> nav.navigate(Routes.catchup(item.id)) },
                onSearch = { type, remoteId -> nav.navigate(Routes.searchInGroup(type, remoteId)) { launchSingleTop = true } },
            )
        }
        composable(
            Routes.SEARCH,
            arguments = listOf(
                navArgument("scope") { type = NavType.StringType },
                navArgument("group") { type = NavType.StringType; nullable = true },
            ),
        ) {
            SearchScreen(onBack = back, onOpenResult = { result ->
                openItem(result.item, PlayContext.category(result.item.categoryRemoteId))
            })
        }
        composable(Routes.BROWSE) {
            VodBrowseScreen(
                onBack = back,
                onOpenCategory = { category -> nav.navigate(Routes.group(category.type, category.remoteId)) },
                onSearch = { nav.navigate(Routes.search(ContentType.VOD)) { launchSingleTop = true } },
                onOpenItem = { item -> openItem(item, PlayContext.SINGLE) },
                onResumeMovie = { item -> nav.navigate(Routes.player(item.id, PlayContext.SINGLE, resume = true)) },
                onResumeEpisode = { series, episode -> nav.navigateToEpisode(series, episode, resume = true) },
            )
        }
        composable(Routes.MOVIE, arguments = listOf(navArgument("streamId") { type = NavType.LongType })) {
            MovieDetailScreen(onBack = back, onPlay = { item, resume -> nav.navigate(Routes.player(item.id, PlayContext.SINGLE, resume)) })
        }
        composable(Routes.SERIES, arguments = listOf(navArgument("streamId") { type = NavType.LongType })) {
            SeriesDetailScreen(onBack = back, onPlayEpisode = { item, episode, resume -> nav.navigateToEpisode(item, episode, resume) })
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
                onExit = back,
                onOpenCatchup = { streamId -> nav.navigate(Routes.catchup(streamId)) },
            )
        }
        composable(Routes.CATCHUP, arguments = listOf(navArgument("streamId") { type = NavType.LongType })) {
            CatchupScreen(onBack = back, onPlay = { channel, program ->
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
            PlayerScreen(onExit = back)
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = back,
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
        composable(Routes.ACCOUNT_INFO) { AccountInfoScreen(onBack = back) }
        composable(Routes.ACCOUNTS) { AccountsScreen(onBack = back, onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) }) }
        composable(Routes.HIDDEN_GROUPS) { HiddenGroupsScreen(onBack = back, onOpenRules = { nav.navigate(Routes.HIDE_RULES) }) }
        composable(Routes.HIDE_RULES) { HideRulesScreen(onBack = back) }
        composable(Routes.FAVORITE_ORDER) { FavoriteOrderScreen(onBack = back) }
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

/** Section courante pour la touche Recherche : films et séries depuis leurs écrans, chaînes sinon. */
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
