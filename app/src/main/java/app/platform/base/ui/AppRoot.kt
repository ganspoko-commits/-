package app.platform.base.ui

import android.app.Activity
import android.graphics.BitmapFactory
import app.platform.base.game.GameActivity
import java.io.File
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.platform.base.BuildConfig
import app.platform.base.auth.AuthScreen
import app.platform.base.auth.AuthViewModel
import app.platform.base.core.AppContainer
import app.platform.base.core.AppLog
import app.platform.base.feedback.FeedbackListScreen
import app.platform.base.feedback.FeedbackListViewModel
import app.platform.base.feedback.FeedbackScreen
import app.platform.base.feedback.FeedbackViewModel
import app.platform.base.feedback.ScreenshotCapture
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Единая навигация приложения. Новые экраны регистрируются здесь как маршруты. */
object Routes {
    const val HOME = "home"
    const val CHANGELOG = "changelog"
    const val FEEDBACK = "feedback"
    const val FEEDBACK_LIST = "feedback_list"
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

        val backEntry by navController.currentBackStackEntryAsState()
        val route = backEntry?.destination?.route
        val showFeedbackButton = route != null && route != Routes.FEEDBACK && route != Routes.FEEDBACK_LIST
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var opening by remember { mutableStateOf(false) }

        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(navController = navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomeScreen(
                        container = container,
                        onOpenChangelog = { navController.navigate(Routes.CHANGELOG) },
                        onOpenFeedbackList = { navController.navigate(Routes.FEEDBACK_LIST) },
                        onGameReport = {
                            scope.launch {
                                val file = File(context.cacheDir, GameActivity.REPORT_FILE)
                                val attachment = try {
                                    BitmapFactory.decodeFile(file.path)?.let { ScreenshotCapture.prepare(it) }
                                } finally {
                                    file.delete()
                                }
                                container.attachmentHolder.set(attachment)
                                AppLog.action("Форма обращения открыта из игры Пупу", buildJsonObject { put("screenshot", attachment != null) })
                                navController.navigate(Routes.FEEDBACK)
                            }
                        },
                    )
                }
                composable(Routes.CHANGELOG) {
                    ChangelogScreen(
                        manager = container.updateManager,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.FEEDBACK) {
                    val feedbackViewModel: FeedbackViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                FeedbackViewModel(
                                    repository = container.feedbackRepository,
                                    holder = container.attachmentHolder,
                                    sessionId = container.eventLogger.sessionId,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                )
                            }
                        },
                    )
                    FeedbackScreen(feedbackViewModel, onClose = { navController.popBackStack() })
                }
                composable(Routes.FEEDBACK_LIST) {
                    val listViewModel: FeedbackListViewModel = viewModel(
                        factory = viewModelFactory { initializer { FeedbackListViewModel(container.feedbackRepository) } },
                    )
                    FeedbackListScreen(listViewModel, onBack = { navController.popBackStack() })
                }
            }
            if (showFeedbackButton) {
                FilledTonalButton(
                    onClick = {
                        if (!opening) {
                            opening = true
                            scope.launch {
                                try {
                                    openFeedback(context, container, navController)
                                } finally {
                                    opening = false
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .systemBarsPadding()
                        .padding(8.dp),
                ) { Text("Сообщить") }
            }
        }
    }
}

/** Снимает экран до перехода (иначе на снимке была бы сама форма) и открывает форму обращения. */
private suspend fun openFeedback(context: Context, container: AppContainer, navController: NavController) {
    val activity = context.findActivity()
    val bitmap = if (activity != null) ScreenshotCapture.captureWindow(activity) else null
    container.attachmentHolder.set(bitmap?.let { ScreenshotCapture.prepare(it) })
    AppLog.action("Форма обращения открыта", buildJsonObject { put("screenshot", bitmap != null) })
    navController.navigate(Routes.FEEDBACK)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
