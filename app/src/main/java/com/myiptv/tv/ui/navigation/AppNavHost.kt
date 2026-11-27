@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.ui.account.AccountInfoScreen
import com.myiptv.tv.ui.account.AccountsScreen
import com.myiptv.tv.ui.account.AddAccountScreen
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText

@Composable
fun AppRoot(viewModel: MainViewModel = hiltViewModel()) {
    val start by viewModel.start.collectAsStateWithLifecycle()
    when (val s = start) {
        StartState.Loading -> Box(Modifier.fillMaxSize().background(AppColors.Background))
        is StartState.Ready -> AppNavHost(s)
    }
}

@Composable
private fun AppNavHost(start: StartState.Ready) {
    val nav = rememberNavController()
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
            // Accueil provisoire (remplacé à l'étape 4).
            ScreenColumn {
                Text("MyIPTV", style = AppText.Display)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ActionButton("Compte", onClick = { nav.navigate(Routes.ACCOUNT_INFO) })
                    ActionButton("Comptes", onClick = { nav.navigate(Routes.ACCOUNTS) })
                }
            }
        }
        composable(Routes.ACCOUNT_INFO) { AccountInfoScreen() }
        composable(Routes.ACCOUNTS) { AccountsScreen(onAddAccount = { nav.navigate(Routes.ADD_ACCOUNT) }) }
    }
}
