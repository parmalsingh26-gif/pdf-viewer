package com.omnidoc.pro.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.omnidoc.pro.ui.home.HomeScreen
import com.omnidoc.pro.ui.viewer.ViewerScreen
import java.net.URLDecoder
import java.net.URLEncoder

@Composable
fun AppNavHost(initialUri: String? = null) {
    val navController = rememberNavController()

    fun navigate(uri: String) {
        val encoded = URLEncoder.encode(uri, "UTF-8")
        navController.navigate("viewer/$encoded")
    }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(onOpenFile = { navigate(it) })
        }
        composable(
            "viewer/{uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType })
        ) { back ->
            val decoded = URLDecoder.decode(back.arguments?.getString("uri") ?: "", "UTF-8")
            ViewerScreen(uriString = decoded, onBack = { navController.popBackStack() })
        }
    }

    androidx.compose.runtime.LaunchedEffect(initialUri) {
        if (initialUri != null) navigate(initialUri)
    }
}
