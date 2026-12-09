package com.intelligentgallery.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.data.GalleryRepository
import com.intelligentgallery.app.ui.GalleryGridScreen
import com.intelligentgallery.app.ui.ImageDetailScreen
import com.intelligentgallery.app.ui.theme.IntelligentGalleryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = GalleryRepository(applicationContext)
        setContent {
            IntelligentGalleryTheme {
                IntelligentGalleryApp(repository = repository)
            }
        }
    }
}

@Composable
private fun IntelligentGalleryApp(repository: GalleryRepository) {
    var images by remember { mutableStateOf<List<GalleryImage>?>(null) }

    LaunchedEffect(Unit) {
        images = withContext(Dispatchers.IO) { repository.loadImages() }
    }

    val loaded = images
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "gallery") {
        composable("gallery") {
            GalleryGridScreen(
                images = loaded,
                onImageClick = { id -> navController.navigate("detail/$id") },
            )
        }
        composable(
            route = "detail/{imageId}",
            arguments = listOf(navArgument("imageId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getString("imageId")
            val selected = loaded.firstOrNull { it.id == id }
            if (selected != null) {
                ImageDetailScreen(
                    image = selected,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
