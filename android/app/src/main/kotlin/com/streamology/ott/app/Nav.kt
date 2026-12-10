package com.streamology.ott.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun OttNav() {
    val session = LocalContext.current.ott.session
    val nav = rememberNavController()

    // Any 401 clears the session; send the viewer back to login and drop the back stack.
    LaunchedEffect(session.signedIn) {
        val target = if (session.signedIn) "home" else "login"
        nav.navigate(target) { popUpTo(0) }
    }

    NavHost(nav, startDestination = if (session.signedIn) "home" else "login") {
        composable("login") { LoginScreen() }
        composable("home") {
            HomeScreen(
                onClip = { nav.navigate("clip/$it") },
                onStream = { nav.navigate("stream/$it") },
                onTag = { nav.navigate("tag/$it") },
                onSearch = { nav.navigate("search") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("tag/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
            val id = it.arguments!!.getInt("id")
            val home = LocalContext.current.ott.home
            ClipListScreen("Tag $id", key = "tag-$id", onBack = { nav.popBackStack() }, onClip = { c -> nav.navigate("clip/$c") }) {
                home.clipsForTag(id)
            }
        }
        composable("search") { SearchScreen(onBack = { nav.popBackStack() }, onClip = { nav.navigate("clip/$it") }) }
        composable("clip/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
            ClipDetailScreen(it.arguments!!.getInt("id"), onBack = { nav.popBackStack() }, onPlay = { id -> nav.navigate("play/clip/$id") })
        }
        composable("stream/{name}") {
            StreamDetailScreen(it.arguments!!.getString("name")!!, onBack = { nav.popBackStack() }, onPlay = { n -> nav.navigate("play/stream/$n") })
        }
        composable("play/clip/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
            PlayerScreen(PlayTarget.Clip(it.arguments!!.getInt("id")), onBack = { nav.popBackStack() })
        }
        composable("play/stream/{name}") {
            PlayerScreen(PlayTarget.Stream(it.arguments!!.getString("name")!!), onBack = { nav.popBackStack() })
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
