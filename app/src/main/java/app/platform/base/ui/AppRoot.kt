package app.platform.base.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.platform.base.auth.AuthScreen
import app.platform.base.auth.AuthViewModel
import app.platform.base.core.AppContainer
import app.platform.base.core.AppLog

/** Единая навигация приложения. Новые экраны регистрируются здесь как маршруты. */
object Routes {
    const val HOME = "home"
    const val CHANGELOG = "changelog"
}

@Composable
fun AppRoot(container: AppContainer) {
    val session by container.auth.session.collectAsStateWithLifecycle()
    if (session == null) {
        val authViewModel: AuthViewModel = viewModel(
            factory = viewModelFactory { initializer { AuthViewModel(container.auth) } },
        )
        AuthScreen(authViewModel)
    } else {
        val navController = rememberNavController()
        // Каждый переход между экранами попадает в журнал событий.
        DisposableEffect(navController) {
            val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
                AppLog.action("Экран: ${destination.route}")
            }
            navController.addOnDestinationChangedListener(listener)
            onDispose { navController.removeOnDestinationChangedListener(listener) }
        }
        NavHost(navController = navController, startDestination = Routes.HOME) {
            composable(Routes.HOME) {
                HomeScreen(
                    container = container,
                    onOpenChangelog = { navController.navigate(Routes.CHANGELOG) },
                )
            }
            composable(Routes.CHANGELOG) {
                ChangelogScreen(
                    manager = container.updateManager,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
