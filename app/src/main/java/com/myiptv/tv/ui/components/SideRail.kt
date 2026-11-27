@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText

enum class RailDestination(val label: String, val icon: ImageVector) {
    SEARCH("Recherche", Icons.Filled.Search),
    LIVE("TV en direct", Icons.Filled.Home),
    MOVIES("Films", Icons.Filled.PlayArrow),
    SERIES("Séries", Icons.AutoMirrored.Filled.List),
    SETTINGS("Réglages", Icons.Filled.Settings),
}

/** Menu latéral permanent (TV en direct / Films / Séries / Réglages + recherche). */
@Composable
fun SideRail(
    selected: RailDestination,
    onSelect: (RailDestination) -> Unit,
    modifier: Modifier = Modifier,
    selectedRequester: FocusRequester? = null,
) {
    Column(
        modifier
            .fillMaxHeight()
            .width(230.dp)
            .background(AppColors.Surface.copy(alpha = 0.6f))
            .padding(vertical = AppDimens.ScreenVertical, horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("MyIPTV", style = AppText.Title, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp))
        RailDestination.values().forEach { destination ->
            val isSelected = destination == selected
            FocusSurface(
                onClick = { onSelect(destination) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isSelected && selectedRequester != null) Modifier.focusRequester(selectedRequester) else Modifier),
                shape = RoundedCornerShape(12.dp),
                focusedScale = 1.03f,
                containerColor = if (isSelected) AppColors.Primary.copy(alpha = 0.25f) else AppColors.Surface.copy(alpha = 0f),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(destination.icon, tint = if (isSelected) AppColors.Primary else AppColors.OnSurface)
                    Spacer(Modifier.width(14.dp))
                    Text(destination.label, style = AppText.BodyStrong)
                }
            }
            if (destination == RailDestination.SEARCH) Spacer(Modifier.height(12.dp))
        }
    }
}
