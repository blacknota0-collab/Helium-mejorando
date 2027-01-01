package com.example.ui.navigation

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.MainTab

internal data class NavDest(
    val tab: MainTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

internal val mainDestinations = listOf(
    NavDest(MainTab.CHATS, "Chats", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    NavDest(MainTab.GROUPS, "Grupos", Icons.Rounded.Groups, Icons.Outlined.Groups),
    NavDest(MainTab.TOOLS, "Herramientas", Icons.Rounded.Build, Icons.Outlined.Build),
    NavDest(MainTab.LIBRARY, "Biblioteca", Icons.Rounded.FolderCopy, Icons.Outlined.FolderCopy),
    NavDest(MainTab.PROFILE, "Tú", Icons.Rounded.Person, Icons.Outlined.PersonOutline),
)

@Composable
internal fun MainBottomBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    val extra = LocalChatColors.current
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        mainDestinations.forEach { dest ->
            val selected = activeTab == dest.tab
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(dest.tab) },
                icon = {
                    Icon(
                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                    )
                },
                label = { Text(dest.label, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = extra.accent,
                    selectedTextColor = extra.accent,
                    indicatorColor = extra.accentSoft,
                ),
                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}"),
            )
        }
    }
}

@Composable
internal fun MainNavigationRail(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    val extra = LocalChatColors.current
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxHeight(),
    ) {
        Spacer(Modifier.padding(top = 12.dp))
        mainDestinations.forEach { dest ->
            val selected = activeTab == dest.tab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(dest.tab) },
                icon = {
                    Icon(
                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                    )
                },
                label = { Text(dest.label, maxLines = 1) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = extra.accent,
                    selectedTextColor = extra.accent,
                    indicatorColor = extra.accentSoft,
                ),
            )
        }
    }
}
