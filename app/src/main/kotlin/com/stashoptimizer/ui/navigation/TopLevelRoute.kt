package com.stashoptimizer.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.ui.graphics.vector.ImageVector

/** The five bottom-bar destinations. Settings and Debug are reached from the top bar instead. */
enum class TopLevelRoute(val route: String, val label: String, val icon: ImageVector) {
    PLAN("plan", "Plan", Icons.Outlined.AutoAwesome),
    STASH("stash", "Stash", Icons.Outlined.GridView),
    GOALS("goals", "Goals", Icons.Outlined.Flag),
    STORAGE("storage", "Storage", Icons.Outlined.Inventory2),
    LOAD("load", "Load", Icons.Outlined.CloudDownload);

    companion object {
        fun fromRoute(route: String?): TopLevelRoute? = entries.firstOrNull { it.route == route }
    }
}
