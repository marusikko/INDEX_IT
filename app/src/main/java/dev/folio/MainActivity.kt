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
                LibraryDatabase.MIGRATION_3_4, LibraryDatabase.MIGRATION_4_5, LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8).build()
        LibraryRepository(db, this)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreInterfaceTheme(getSharedPreferences("profile", MODE_PRIVATE))
        language = getSharedPreferences("profile", MODE_PRIVATE).getString("language", null)
            ?: (0 until resources.configuration.locales.size()).map { resources.configuration.locales[it].language }.firstOrNull { it in languages } ?: "en"
        getSharedPreferences("profile", MODE_PRIVATE).edit().remove("kinoKey").apply()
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
        val stored by model.state.collectAsStateWithLifecycle()
        val busy by model.busy.collectAsStateWithLifecycle()
        val messages = remember { SnackbarHostState() }
        val settings = remember { getSharedPreferences("profile", MODE_PRIVATE) }
        var teaching by rememberSaveable { mutableStateOf(!settings.getBoolean("tourDone",false)) }
        var guide by remember { mutableStateOf(Guide()) }
        val lesson = if (teaching) guide else null
        val sample = lesson?.sample
        val shelf by rememberUpdatedState(if (lesson == null) stored else {
            val f = lesson.selection
            val items = listOfNotNull(sample) + stored.all
            stored.copy(selection=f, categories=lesson.tabs, all=items, pages=items.filter {
                (f.status == null || it.stage == f.status) && (!f.favorites || it.favorite) && it.title.contains(f.query,true)
            }.groupBy { it.categoryId })
        })
        val scope = rememberCoroutineScope()
        LaunchedEffect(lesson) {
            if (lesson != null && lesson.step == 0 && nav.currentDestination?.route != "library") nav.popBackStack("library",false)
            if (lesson != null) lesson.poster = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                practicePoster(cacheDir)
            }
        }
        fun finishTour() {
            settings.edit().putBoolean("tourDone",true).apply()
            if (nav.currentDestination?.route != "library") nav.popBackStack("library",false)
            teaching=false
        }
        LaunchedEffect(guide.step) { if (guide.step==14) finishTour() }
        var addingGlass by rememberSaveable { mutableStateOf(false) }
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
                        is Effect.Created -> if (addingGlass && nav.currentDestination?.route == "library") {
                            addingGlass = false
                            nav.navigate("entry/${event.id}")
                        } else if (nav.currentDestination?.route == "add") {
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
        CompositionLocalProvider(LocalGuide provides lesson, LocalTicksEnabled provides haptics, LocalArtwork provides (if(teaching) guide.drawing else art)) {
            val windows = remember { GlassWindows() }
            CompositionLocalProvider(LocalGlassWindows provides windows) {
            Box(Modifier.fillMaxSize().background(Sheet).behindGlassWindows(windows)) {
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
                        val liveShelf = if (lesson == null) model.state.collectAsState().value else shelf
                        key(liveShelf.categories.map { it.id }) {
                        val library: @Composable () -> Unit = {
                            Library(liveShelf, { if (lesson == null) model.change(it) else lesson.selection = it }, model::toggle,
                                open = { lesson?.advance(9,10); nav.navigate("entry/$it") { launchSingleTop = true } },
                                move = model::moveEntry, remove = model::remove, profile = { profile = true },
                                add = { lesson?.advance(6,8); if (glass) addingGlass = true else nav.navigate("add") { launchSingleTop = true } },
                                artwork = { if(lesson!=null) { lesson.drawing=true; lesson.advance(5,7) } else showArt(!art) }, reorder = model::reorder, setIcon = { id,icon ->
                                    if (lesson == null) model.setIcon(id,icon)
                                    else lesson.tabs = lesson.tabs.map { if (it.id == id) it.copy(icon=icon) else it }
                                }, arrange = { ids ->
                                    if (lesson == null) model.arrange(ids) else lesson.tabs = lesson.tabs.withTabs(ids)
                                }, rename = model::rename, addTab = model::addTab, removeTab = model::removeTab, purgeTab = model::purgeTab)
                        }
                        if (glass) GlassReveal(addingGlass, profile, library) {
                            androidx.activity.compose.BackHandler { addingGlass = false }
                            CreateEntry(if (lesson != null) "MOVIE" else liveShelf.selection.categoryId,
                                liveShelf.categories, busy != null, { addingGlass = false }, { entry, cover ->
                                    if (lesson == null) model.create(entry, cover) else {
                                        lesson.sample = entry.copy(id = PRACTICE_ID, coverPath = lesson.poster)
                                        lesson.selection = Selection(categoryId = "MOVIE")
                                        addingGlass = false
                                        lesson.step = 9
                                    }
                                }, liveShelf.all)
                        } else library()
                        }
                        }
                    }
                    composable("entry/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { route ->
                        val id = route.arguments!!.getLong("id")
                        val entry = shelf.all.firstOrNull { it.id == id }
                        if (entry != null) {
                            val category = shelf.categories.firstOrNull { it.id == entry.categoryId }
                            CompositionLocalProvider(ScreenMotion provides this) {
                            Details(entry, category?.displayTitle().orEmpty(), { nav.popBackStack() }, { model.rate(id, it) },
                                { lesson?.advance(10,11); nav.navigate("paint/$id") { launchSingleTop = true } }, { model.remove(id) }, { nav.navigate("edit/$id") { launchSingleTop = true } },
                                { model.stage(id, it) }, { raw, flush -> model.history(id,raw,flush) }, { text, flush -> model.describe(id, text, flush) })
                            }
                        }
                    }
                    composable("paint/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { route ->
                        val id = route.arguments!!.getLong("id")
                        shelf.all.firstOrNull { it.id == id }?.let { entry ->
                            PaintCover(entry, busy != null, { nav.popBackStack() }) { image ->
                                if (lesson==null || id!=PRACTICE_ID) model.draw(id,image)
                                else scope.launch {
                                    val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        val out = java.io.File(cacheDir,"lesson-drawing.png")
                                        out.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
                                        out.absolutePath
                                    }
                                    lesson.sample=entry.copy(drawingPath=path)
                                    nav.popBackStack("library",false)
                                    lesson.step=5
                                }
                            }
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
                        if (shelf.ready) CreateEntry(if (lesson!=null) "MOVIE" else shelf.selection.categoryId, shelf.categories,
                            busy != null, { nav.popBackStack() }, { entry,cover ->
                                if (lesson==null) model.create(entry,cover) else {
                                    lesson.sample = entry.copy(id=PRACTICE_ID,coverPath=lesson.poster)
                                    lesson.selection = Selection(categoryId="MOVIE")
                                    nav.popBackStack("library",false)
                                    lesson.step=9
                                }
                            }, shelf.all)
                    }
                }

                } }
                ProfilePanel(profile, { profile = false }, shelf.all.size, haptics, theme, choose,
                    setHaptics = {
                        haptics = it
                        prefs.edit().putBoolean("haptics", it).apply()
                    }, busy = busy != null, export = model::export, restore = model::restore, tutorial = { guide = Guide(); teaching = true })
                if (teaching && shelf.ready && !profile && LocalIntro.current == null) Tutorial(guide, ::finishTour)
                busy?.let {
                    LinearProgressIndicator(Modifier.statusBarsPadding().fillMaxWidth(), color = Signal)
                }
                SnackbarHost(messages, Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding().imePadding().padding(bottom = 12.dp))
            }
            }
        }
    }
}
