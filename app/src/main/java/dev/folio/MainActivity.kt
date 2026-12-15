@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package dev.folio

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import androidx.room.Room
import dev.folio.data.*
import dev.folio.ui.*
import kotlinx.coroutines.launch

class LibraryApp : Application(), coil.ImageLoaderFactory {
    override fun newImageLoader() = coil.ImageLoader.Builder(this)
        .okHttpClient { catalogHttp }.build()

    val repository by lazy {
        val db = Room.databaseBuilder(this, LibraryDatabase::class.java, "library.db")
            .addMigrations(LibraryDatabase.MIGRATION_1_2, LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4, LibraryDatabase.MIGRATION_4_5, LibraryDatabase.MIGRATION_5_6).build()
        LibraryRepository(db, this)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        language = getSharedPreferences("profile", MODE_PRIVATE).getString("language", null)
            ?: java.util.Locale.getDefault().language.takeIf { it in languages } ?: "en"
        enableEdgeToEdge()
        setContent {
            val prefs = remember { getSharedPreferences("profile", MODE_PRIVATE) }
            var theme by remember { mutableStateOf(Appearance.valueOf(prefs.getString("theme", "System")!!)) }
            val dark = theme == Appearance.Dark || (theme == Appearance.System && androidx.compose.foundation.isSystemInDarkTheme())
            SideEffect {
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            FolioTheme(dark) {
                Launch(savedInstanceState == null) {
                    App(theme, { theme = it; prefs.edit().putString("theme", it.name).apply() })
                }
            }
        }
    }

    @Composable
    private fun App(theme: Appearance, choose: (Appearance) -> Unit, model: LibraryViewModel = viewModel()) {
        val nav = rememberNavController()
        val shelf by model.state.collectAsStateWithLifecycle()
        val busy by model.busy.collectAsStateWithLifecycle()
        val messages = remember { SnackbarHostState() }
        var profile by rememberSaveable { mutableStateOf(false) }
        val prefs = remember { getSharedPreferences("profile", MODE_PRIVATE) }
        var haptics by remember { mutableStateOf(prefs.getBoolean("haptics", true)) }

        var art by remember { mutableStateOf(prefs.getBoolean("drawings", false)) }
        fun showArt(value: Boolean) {
            art = value
            prefs.edit().putBoolean("drawings", value).apply()
        }

        LaunchedEffect(model, nav) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.effects.collect { event ->
                    when (event) {
                        is Effect.Drawn -> if (nav.currentDestination?.route == "paint/{id}" &&
                            nav.currentBackStackEntry?.arguments?.getLong("id") == event.id) {
                            nav.popBackStack()
                        }
                        is Effect.Edited -> if (nav.currentDestination?.route == "edit/{id}" &&
                            nav.currentBackStackEntry?.arguments?.getLong("id") == event.id) nav.popBackStack()
                        is Effect.Created -> if (nav.currentDestination?.route == "add") {
                            nav.navigate("entry/${event.id}") { popUpTo("library") }
                        }
                        is Effect.Removed -> if (nav.currentBackStackEntry?.arguments?.getLong("id") == event.id) {
                            nav.popBackStack()
                        }
                        is Effect.Message -> launch { messages.showSnackbar(tr(event.text)) }
                    }
                }
            }
        }
        CompositionLocalProvider(LocalTicksEnabled provides haptics, LocalArtwork provides art) {
            Box(Modifier.fillMaxSize().background(Sheet)) {
                SharedTransitionLayout {
                CompositionLocalProvider(SharedShelf provides this) {
                NavHost(nav, startDestination = "library",
                    enterTransition = { fadeIn(tween(290, 85)) },
                    exitTransition = { fadeOut(tween(190)) },
                    popEnterTransition = { fadeIn(tween(280, 80)) },
                    popExitTransition = { fadeOut(tween(200)) }
                ) {
                    composable("library") {
                        CompositionLocalProvider(ScreenMotion provides this) {
                        Library(shelf, model::change, model::toggle,
                            open = { nav.navigate("entry/$it") { launchSingleTop = true } },
                            remove = model::remove, profile = { profile = true },
                            add = { nav.navigate("add") { launchSingleTop = true } },
                            artwork = { showArt(!art) }, reorder = model::reorder, setIcon = model::setIcon, arrange = model::arrange, rename = model::rename)
                        }
                    }
                    composable("entry/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { route ->
                        val id = route.arguments!!.getLong("id")
                        val entry = shelf.all.firstOrNull { it.id == id }
                        if (entry != null) {
                            val category = shelf.categories.firstOrNull { it.id == entry.categoryId }
                            CompositionLocalProvider(ScreenMotion provides this) {
                            Details(entry, category?.displayTitle().orEmpty(), { nav.popBackStack() }, { model.rate(id, it) },
                                { nav.navigate("paint/$id") { launchSingleTop = true } }, { model.remove(id) }, { nav.navigate("edit/$id") { launchSingleTop = true } },
                                { model.stage(id, it) }, { text, flush -> model.describe(id, text, flush) })
                            }
                        }
                    }
                    composable("paint/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { route ->
                        val id = route.arguments!!.getLong("id")
                        shelf.all.firstOrNull { it.id == id }?.let { entry ->
                            PaintCover(entry, busy != null, { nav.popBackStack() }) { model.draw(id, it) }
                        }
                    }
                    composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType }),
                        enterTransition = { slideInVertically(tween(290)) { it / 2 } + fadeIn() },
                        popExitTransition = { slideOutVertically(tween(230)) { it / 2 } + fadeOut() }) { route ->
                        val id = route.arguments!!.getLong("id")
                        shelf.all.firstOrNull { it.id == id }?.let { entry ->
                            CreateEntry(entry.categoryId, shelf.categories, busy != null,
                                { nav.popBackStack() }, model::edit, shelf.all, entry)
                        }
                    }
                    composable("add", enterTransition = {
                        slideInVertically(tween(290)) { it / 2 } + fadeIn()
                    }, popExitTransition = { slideOutVertically(tween(230)) { it / 2 } + fadeOut() }) {
                        if (shelf.ready) CreateEntry(shelf.selection.categoryId, shelf.categories,
                            busy != null, { nav.popBackStack() }, model::create, shelf.all)
                    }
                }

                } }
                ProfilePanel(profile, { profile = false }, shelf.all.size, haptics, theme, choose,
                    setHaptics = {
                        haptics = it
                        prefs.edit().putBoolean("haptics", it).apply()
                    }, busy = busy != null, export = model::export, restore = model::restore, sync = model::sync)
                busy?.let {
                    LinearProgressIndicator(Modifier.statusBarsPadding().fillMaxWidth(), color = Signal)
                }
                SnackbarHost(messages, Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding().imePadding().padding(bottom = 12.dp))
            }
        }
    }
}
