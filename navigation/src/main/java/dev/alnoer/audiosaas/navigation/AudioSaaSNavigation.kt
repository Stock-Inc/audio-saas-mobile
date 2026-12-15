package dev.alnoer.audiosaas.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import dev.alnoer.audiosaas.feature.upload.VoiceRecordingRoute
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import dev.alnoer.audiosaas.feature.recordings.RecordingOrganizationScreen
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.alnoer.audiosaas.core.designsystem.component.AudioDestination
import dev.alnoer.audiosaas.core.designsystem.component.AudioSnackbarHost
import dev.alnoer.audiosaas.core.designsystem.component.AudioSnackbarType
import dev.alnoer.audiosaas.core.designsystem.component.showAudioSnackbar
import dev.alnoer.audiosaas.feature.auth.domain.model.AuthState
import dev.alnoer.audiosaas.feature.auth.presentation.AuthSessionViewModel
import dev.alnoer.audiosaas.feature.auth.presentation.AuthViewModel
import dev.alnoer.audiosaas.feature.folders.FoldersScreen
import dev.alnoer.audiosaas.feature.home.OverviewScreen
import dev.alnoer.audiosaas.feature.onboarding.OnboardingScreen
import dev.alnoer.audiosaas.feature.preferences.PreferencesViewModel
import dev.alnoer.audiosaas.feature.recordings.HistoryScreen
import dev.alnoer.audiosaas.feature.recordings.ResultScreen
import dev.alnoer.audiosaas.feature.upload.UploadRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private object AppRoute {
    const val ONBOARDING = "onboarding"
    const val OVERVIEW = "overview"
    const val HISTORY = "history"
    const val FOLDERS = "folders"
    const val RESULT = "result/{audioId}?uploadWarning={uploadWarning}"
    const val TRASH = "trash"
    const val AUDIO = "audio/{audioId}"
    const val UPLOAD = "upload"
    const val RECORD = "record"
}

internal data class AppStartupState(
    val startDestination: String,
    val showIntroduction: Boolean,
)

internal fun resolveAppStartupState(
    isFirstTimeLaunch: Boolean,
    isAuthenticated: Boolean,
): AppStartupState = AppStartupState(
    startDestination = if (isAuthenticated) AppRoute.OVERVIEW else AppRoute.ONBOARDING,
    showIntroduction = isFirstTimeLaunch && !isAuthenticated,
)

@Composable
fun AudioSaaSNavigation(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    fun selectDestination(destination: AudioDestination) {
        navController.navigate(
            when (destination) {
                AudioDestination.Overview -> AppRoute.OVERVIEW
                AudioDestination.Recordings -> AppRoute.HISTORY
                AudioDestination.Folders -> AppRoute.FOLDERS
            }
        )
    }
    val preferencesViewModel: PreferencesViewModel = hiltViewModel()
    val authSessionViewModel: AuthSessionViewModel = hiltViewModel()
    val isFirstTimeLaunch = preferencesViewModel.isFirstTimeLaunch
        .collectAsStateWithLifecycle(initialValue = null)
        .value
    val isAuthenticated = authSessionViewModel.isAuthenticated
        .collectAsStateWithLifecycle(initialValue = null)
        .value
    if (isFirstTimeLaunch == null || isAuthenticated == null) return

    val startupState = remember {
        resolveAppStartupState(
            isFirstTimeLaunch = isFirstTimeLaunch,
            isAuthenticated = isAuthenticated,
        )
    }

    LaunchedEffect(isAuthenticated) {
        if (!isAuthenticated) {
            val currentRoute = navController.currentBackStackEntryFlow
                .first()
                .destination
                .route
            if (currentRoute != AppRoute.ONBOARDING) {
                navController.navigate(AppRoute.ONBOARDING) {
                    popUpTo(navController.graph.id) {
                        inclusive = true
                    }
                    launchSingleTop = true
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startupState.startDestination,
        modifier = modifier,
    ) {
        composable(AppRoute.ONBOARDING) {
            val authViewModel: AuthViewModel = hiltViewModel()
            val snackbarHostState = remember { SnackbarHostState() }
            val coroutineScope = rememberCoroutineScope()

            val authLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                authViewModel.processAuthResult(result.data)
            }
            val authState = authViewModel.authState.collectAsStateWithLifecycle().value
            val loginInProgress = authViewModel.loginInProgress.collectAsStateWithLifecycle().value
            val authAvailable = !loginInProgress &&
                (authState is AuthState.NotStarted || authState is AuthState.Failure)

            LaunchedEffect(authState) {
                when (authState) {
                    is AuthState.Failure -> snackbarHostState.showAudioSnackbar(
                        message = authState.message,
                        type = AudioSnackbarType.Error,
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    AuthState.Success -> navController.navigate(AppRoute.OVERVIEW) {
                        popUpTo(AppRoute.ONBOARDING) {
                            inclusive = true
                        }
                    }

                    else -> {}
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                OnboardingScreen(
                    onFinished = {
                        if (authAvailable) {
                            coroutineScope.launch {
                                try {
                                    val loginIntent = authViewModel.getLoginIntent()
                                    if (loginIntent == null) {
                                        snackbarHostState.showAudioSnackbar(
                                            message = "Не удалось начать вход. Попробуйте ещё раз.",
                                            type = AudioSnackbarType.Error,
                                            withDismissAction = true,
                                            duration = SnackbarDuration.Long,
                                        )
                                        return@launch
                                    }

                                    preferencesViewModel.setNotFirstTimeLaunch()
                                    authLauncher.launch(loginIntent)
                                } catch (exception: CancellationException) {
                                    authViewModel.cancelLogin()
                                    throw exception
                                } catch (_: Exception) {
                                    authViewModel.cancelLogin()
                                    snackbarHostState.showAudioSnackbar(
                                        message = "Не удалось сохранить настройки. Попробуйте ещё раз.",
                                        type = AudioSnackbarType.Error,
                                        withDismissAction = true,
                                        duration = SnackbarDuration.Long,
                                    )
                                }
                            }
                        }
                    },
                    nextButtonEnabled = authAvailable,
                    showIntroduction = isFirstTimeLaunch && startupState.showIntroduction,
                    modifier = Modifier,
                )
                AudioSnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                )
            }
        }
        composable(AppRoute.OVERVIEW) {
            OverviewScreen(
                onDestinationSelected = ::selectDestination,
                onRecordingSelected = { id -> navController.navigate("audio/$id") },
                onNewRecording = { navController.navigate(AppRoute.UPLOAD) },
                onRecordVoice = { navController.navigate(AppRoute.RECORD) },
                onViewAll = { navController.navigate(AppRoute.HISTORY) },
                modifier = Modifier,
            )
        }
        composable(
            AppRoute.HISTORY + "?tagId={tagId}",
            arguments = listOf(navArgument("tagId") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) {
            HistoryScreen(
                onDestinationSelected = ::selectDestination,
                onRecordingSelected = { id -> navController.navigate("audio/$id") },
                onTrash = { navController.navigate(AppRoute.TRASH) },
                onNewRecording = { navController.navigate(AppRoute.UPLOAD) },
                onRecordVoice = { navController.navigate(AppRoute.RECORD) },
                modifier = Modifier,
            )
        }
        composable(AppRoute.FOLDERS) {
            FoldersScreen(
                onDestinationSelected = ::selectDestination,
                onRecordingSelected = { id -> navController.navigate("audio/$id") },
                onTagSelected = { id -> navController.navigate("history?tagId=$id") },
                modifier = Modifier,
            )
        }
        composable(AppRoute.RECORD) {
            VoiceRecordingRoute(
                onBack = { navController.popBackStack() },
                onUploaded = { id, warning ->
                    navController.navigate(uploadResultRoute(id, warning)) {
                        popUpTo(AppRoute.RECORD) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(AppRoute.UPLOAD) {
            UploadRoute(
                onBack = { navController.popBackStack() },
                onUploaded = { id, warning ->
                    navController.navigate(uploadResultRoute(id, warning)) {
                        popUpTo(AppRoute.UPLOAD) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                modifier = Modifier,
            )
        }
        composable(AppRoute.AUDIO) {
            RecordingOrganizationScreen(onBack = { navController.popBackStack() },
                onResult = { id -> navController.navigate("result/$id") })
        }
        composable(AppRoute.TRASH) {
            dev.alnoer.audiosaas.feature.recordings.TrashScreen(onBack = { navController.popBackStack() })
        }
        composable(
            AppRoute.RESULT,
            arguments = listOf(navArgument("uploadWarning") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) {
            ResultScreen(
                onBack = { navController.popBackStack() },
                modifier = Modifier,
            )
        }
    }
}
