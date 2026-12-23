package com.plaayoo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import android.graphics.Color
import android.net.Uri
import com.plaayoo.app.ui.library.FoldersScreen
import com.plaayoo.app.ui.library.PermissionGate
import com.plaayoo.app.ui.library.SearchScreen
import com.plaayoo.app.ui.library.SettingsScreen
import com.plaayoo.app.ui.library.VideosScreen
import com.plaayoo.app.ui.theme.PlaayooTheme
import com.plaayoo.app.ui.theme.blurBehindSheets
import androidx.compose.foundation.layout.fillMaxSize
import com.plaayoo.app.ui.network.BrowseScreen
import com.plaayoo.app.ui.network.NetworkScreen

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_OPEN_FOLDER = "openFolder" }

    override fun onCreate(savedInstanceState: Bundle?) {
        // A fresh start from the player's Back: reopen the folder the video was in.
        val openFolder = if (savedInstanceState == null) intent.getStringExtra(EXTRA_OPEN_FOLDER) else null
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            PlaayooTheme {
                PermissionGate {
                    val nav = rememberNavController()
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        if (openFolder != null && (nav.currentDestination?.route ?: "folders") == "folders") nav.navigate("folder/${Uri.encode(openFolder)}")
                    }
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().blurBehindSheets()
                    ) {
                    NavHost(
                        navController = nav,
                        startDestination = "folders",
                        enterTransition = { slideInHorizontally { it / 6 } + fadeIn() },
                        exitTransition = { fadeOut() },
                        popEnterTransition = { fadeIn() },
                        popExitTransition = { slideOutHorizontally { it / 6 } + fadeOut() },
                    ) {
                        composable("folders") {
                            FoldersScreen(
                                onOpenFolder = { nav.navigate("folder/${Uri.encode(it)}") },
                                onSearch = { nav.navigate("search") },
                                onSettings = { nav.navigate("settings") },
                                onOpenShow = { nav.navigate("show/${Uri.encode(it)}") },
                                onHistory = { nav.navigate("history") },
                            )
                        }
                        composable(
                            "show/{key}",
                            arguments = listOf(navArgument("key") { type = NavType.StringType }),
                        ) { entry ->
                            com.plaayoo.app.ui.library.ShowScreen(entry.arguments?.getString("key").orEmpty(), onBack = { nav.popBackStack() })
                        }
                        composable("history") { com.plaayoo.app.ui.library.HistoryScreen(onBack = { nav.popBackStack() }) }
                        composable(
                            "folder/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType }),
                        ) { entry ->
                            VideosScreen(
                                folderId = entry.arguments?.getString("id").orEmpty(),
                                onBack = { nav.popBackStack() },
                            )
                        }
                        composable("search") { SearchScreen(onBack = { nav.popBackStack() }) }
                        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }, onNetwork = { nav.navigate("network") }, onHistory = { nav.navigate("history") }) }
                        composable("network") {
                            NetworkScreen(
                                onBack = { nav.popBackStack() },
                                onBrowse = { uri, title -> nav.navigate("browse?u=${Uri.encode(uri.toString())}&t=${Uri.encode(title)}") },
                            )
                        }
                        composable(
                            "browse?u={u}&t={t}",
                            arguments = listOf(
                                navArgument("u") { type = NavType.StringType; defaultValue = "" },
                                navArgument("t") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            val u = Uri.parse(entry.arguments?.getString("u").orEmpty())
                            BrowseScreen(
                                uri = u,
                                title = entry.arguments?.getString("t").orEmpty(),
                                onBack = { nav.popBackStack() },
                                onOpenFolder = { child, title -> nav.navigate("browse?u=${Uri.encode(child.toString())}&t=${Uri.encode(title)}") },
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}
