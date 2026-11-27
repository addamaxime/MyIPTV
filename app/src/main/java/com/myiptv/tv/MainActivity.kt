package com.myiptv.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.myiptv.tv.ui.navigation.AppRoot
import com.myiptv.tv.ui.theme.MyIptvTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MyIptvTheme {
                AppRoot()
            }
        }
    }
}
