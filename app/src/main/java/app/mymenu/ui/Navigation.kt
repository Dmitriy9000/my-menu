package app.mymenu.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.mymenu.R
import app.mymenu.ui.history.HistoryScreen
import app.mymenu.ui.manual.ManualScreen
import app.mymenu.ui.meal.MealScreen
import app.mymenu.ui.product.ProductScreen
import app.mymenu.ui.scan.ScanScreen
import app.mymenu.ui.settings.SettingsPage
import app.mymenu.ui.settings.SettingsPageScreen
import app.mymenu.ui.settings.SettingsScreen
import app.mymenu.ui.body.BodyScreen
import app.mymenu.ui.diary.DiaryScreen
import app.mymenu.ui.entry.EntryScreen
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable object TodayRoute
@Serializable object BodyRoute
@Serializable object HistoryRoute
@Serializable object SettingsRoute
@Serializable data class SettingsPageRoute(val page: SettingsPage)
/** [epochDay] is the diary day the scanned food is logged to. */
@Serializable data class ScanRoute(val epochDay: Long)
@Serializable data class ProductRoute(val barcode: String, val epochDay: Long)
@Serializable data class EntryRoute(val id: Long)
@Serializable data class MealRoute(val photoPath: String, val epochDay: Long)
/** Manual product entry: new (optionally for a [barcode]), or editing [productId] (0 = none). */
@Serializable data class ManualRoute(val epochDay: Long, val barcode: String? = null, val productId: Long = 0)

private enum class Tab(val route: Any, val routeClass: KClass<*>, @StringRes val label: Int, val icon: ImageVector) {
    TODAY(TodayRoute, TodayRoute::class, R.string.nav_diary, Icons.Outlined.Restaurant),
    BODY(BodyRoute, BodyRoute::class, R.string.nav_body, Icons.Outlined.MonitorWeight),
    HISTORY(HistoryRoute, HistoryRoute::class, R.string.nav_history, Icons.Outlined.CalendarMonth),
    SETTINGS(SettingsRoute, SettingsRoute::class, R.string.nav_settings, Icons.Outlined.Settings),
}

@Composable
fun MyMenuNavHost() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val onTab = Tab.entries.any { tab -> current?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true }

    /** Switches tabs the same way the bottom bar does. */
    fun openTab(route: Any) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        bottomBar = {
            if (onTab) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = current?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true,
                            onClick = { openTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // Full-screen routes (scan, product) handle insets themselves.
        NavHost(nav, startDestination = TodayRoute, modifier = if (onTab) Modifier.padding(padding) else Modifier) {
            composable<TodayRoute> {
                DiaryScreen(
                    onScan = { date -> nav.navigate(ScanRoute(date.toEpochDay())) },
                    onEditEntry = { id -> nav.navigate(EntryRoute(id)) },
                    onAddManually = { date -> nav.navigate(ManualRoute(date.toEpochDay())) },
                )
            }
            composable<BodyRoute> { BodyScreen(onOpenSettings = { nav.navigate(SettingsPageRoute(SettingsPage.BODY)) }) }
            composable<HistoryRoute> { HistoryScreen(onOpenDiary = { openTab(TodayRoute) }) }
            composable<SettingsRoute> { SettingsScreen(onOpen = { nav.navigate(SettingsPageRoute(it)) }) }
            composable<SettingsPageRoute> { entry ->
                SettingsPageScreen(entry.toRoute<SettingsPageRoute>().page, onBack = { nav.popBackStack() })
            }
            composable<ScanRoute> { entry ->
                val day = entry.toRoute<ScanRoute>().epochDay
                ScanScreen(
                    // Replace the scanner so Back from the product returns to the diary.
                    onBarcode = { code -> nav.navigate(ProductRoute(code, day)) { popUpTo<ScanRoute> { inclusive = true } } },
                    onMealPhoto = { path -> nav.navigate(MealRoute(path, day)) { popUpTo<ScanRoute> { inclusive = true } } },
                    onBack = { nav.popBackStack() },
                )
            }
            composable<ProductRoute> { entry ->
                val day = entry.toRoute<ProductRoute>().epochDay
                ProductScreen(
                    onBack = { nav.popBackStack() },
                    onScanAgain = { nav.navigate(ScanRoute(day)) { popUpTo<ProductRoute> { inclusive = true } } },
                    onManual = { code -> nav.navigate(ManualRoute(day, barcode = code)) { popUpTo<ProductRoute> { inclusive = true } } },
                    onEdit = { id -> nav.navigate(ManualRoute(day, productId = id)) { popUpTo<ProductRoute> { inclusive = true } } },
                    onLogged = { nav.popBackStack(TodayRoute, inclusive = false) },
                )
            }
            composable<EntryRoute> { EntryScreen(onDone = { nav.popBackStack() }) }
            composable<ManualRoute> {
                ManualScreen(
                    onBack = { nav.popBackStack() },
                    onOpenSettings = { nav.navigate(SettingsPageRoute(SettingsPage.AI)) },
                    onSaved = { nav.popBackStack(TodayRoute, inclusive = false) },
                )
            }
            composable<MealRoute> {
                MealScreen(
                    onBack = { nav.popBackStack() },
                    // Settings opens on top; Back returns here to retry with the key.
                    onOpenSettings = { nav.navigate(SettingsPageRoute(SettingsPage.AI)) },
                    onSaved = { nav.popBackStack(TodayRoute, inclusive = false) },
                )
            }
        }
    }
}
