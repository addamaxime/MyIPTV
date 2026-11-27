@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText

/** Racine de l'interface (squelette de l'étape 1). */
@Composable
fun AppRoot() {
    Box(Modifier.fillMaxSize().background(AppColors.Background), contentAlignment = Alignment.Center) {
        Text("MyIPTV", style = AppText.Display)
    }
}
