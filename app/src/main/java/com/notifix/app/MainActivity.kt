package com.notifix.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.notifix.app.ui.NotifixViewModel
import com.notifix.app.ui.screens.AppsScreen
import com.notifix.app.ui.screens.HomeScreen
import com.notifix.app.ui.screens.LibraryScreen
import com.notifix.app.ui.screens.SettingsScreen
import com.notifix.app.ui.theme.NotifixTheme
import com.notifix.app.util.SystemUiActions
import kotlinx.coroutines.launch

private enum class TopDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home),
    APPS(R.string.nav_apps, Icons.Rounded.Apps, Icons.Outlined.Apps),
    LIBRARY(R.string.nav_library, Icons.Rounded.Collections, Icons.Outlined.Collections),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: NotifixViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully via permission check on action */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !SystemUiActions.hasNotificationPermission(this)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            NotifixTheme {
                NotifixRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun NotifixRoot(viewModel: NotifixViewModel) {
    val destinations = TopDestination.entries
    val pagerState = rememberPagerState(
        initialPage = TopDestination.HOME.ordinal,
        pageCount = { destinations.size }
    )
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Material 3 Emphasized Decelerate curve (~400ms) for silky, unhurried tab & card transitions
    val pageAnimSpec = remember {
        tween<Float>(
            durationMillis = 400,
            easing = CubicBezierEasing(0.18f, 0.0f, 0.0f, 1.0f)
        )
    }

    val navigateTo: (TopDestination) -> Unit = { target ->
        coroutineScope.launch {
            pagerState.animateScrollToPage(
                page = target.ordinal,
                animationSpec = pageAnimSpec
            )
        }
    }

    BackHandler(enabled = pagerState.currentPage != TopDestination.HOME.ordinal) {
        navigateTo(TopDestination.HOME)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            destinations.forEachIndexed { index, destination ->
                val selected = pagerState.currentPage == index
                item(
                    selected = selected,
                    onClick = { navigateTo(destination) },
                    icon = {
                        Icon(
                            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                            contentDescription = stringResource(destination.labelRes)
                        )
                    },
                    label = { Text(stringResource(destination.labelRes)) }
                )
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 3,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (destinations[page]) {
                    TopDestination.HOME -> HomeScreen(
                        viewModel = viewModel,
                        onNavigateToLibrary = { navigateTo(TopDestination.LIBRARY) },
                        onNavigateToApps = { filter ->
                            coroutineScope.launch {
                                if (filter != null) {
                                    viewModel.applyQuickAppFilter(filter)
                                    // Let pre-composed AppsScreen settle its filter pass before animating
                                    withFrameNanos { }
                                }
                                pagerState.animateScrollToPage(
                                    page = TopDestination.APPS.ordinal,
                                    animationSpec = pageAnimSpec
                                )
                            }
                        }
                    )

                    TopDestination.APPS -> AppsScreen(viewModel = viewModel)
                    TopDestination.LIBRARY -> LibraryScreen(viewModel = viewModel)
                    TopDestination.SETTINGS -> SettingsScreen(viewModel = viewModel)
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            )
        }
    }
}
