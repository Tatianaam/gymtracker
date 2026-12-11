package com.tatiana.gymtracker.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.data.ProfileEntity
import kotlinx.coroutines.flow.map

object Routes {
    const val DASHBOARD = "dashboard"
    const val PROFILE = "profile"
    const val IMPORT = "import"
    const val NEW_WORKOUT = "workout/new"
    const val CURRENT = "current/{id}?prompt={prompt}"
    fun current(id: String, prompt: Boolean) = "current/$id?prompt=$prompt"
}

private sealed interface ProfileState {
    data object Loading : ProfileState
    data class Loaded(val profile: ProfileEntity?) : ProfileState
}

@Composable
fun GymTrackerApp(
    repository: GymRepository,
    openWorkoutId: String?,
    onWorkoutOpened: () -> Unit,
) {
    val profileFlow = remember(repository) {
        repository.profile.map<ProfileEntity?, ProfileState> { ProfileState.Loaded(it) }
    }
    val profileState by profileFlow.collectAsStateWithLifecycle(initialValue = ProfileState.Loading)

    when (val state = profileState) {
        ProfileState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is ProfileState.Loaded ->
            if (state.profile == null) {
                ProfileScreen(repository, profile = null, isSetup = true, onBack = {})
            } else {
                val nav = rememberNavController()
                LaunchedEffect(openWorkoutId) {
                    if (openWorkoutId != null) {
                        nav.openCurrentWorkout(openWorkoutId, prompt = false)
                        onWorkoutOpened()
                    }
                }
                AppNavHost(nav, repository, state.profile)
            }
    }
}

fun NavHostController.openCurrentWorkout(id: String, prompt: Boolean) {
    navigate(Routes.current(id, prompt)) {
        popUpTo(Routes.DASHBOARD)
        launchSingleTop = true
    }
}

@Composable
private fun AppNavHost(nav: NavHostController, repository: GymRepository, profile: ProfileEntity) {
    NavHost(navController = nav, startDestination = Routes.DASHBOARD) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                repository = repository,
                onNewWorkout = { nav.navigate(Routes.NEW_WORKOUT) },
                onContinue = { nav.openCurrentWorkout(it, prompt = true) },
                onProfile = { nav.navigate(Routes.PROFILE) },
                onImport = { nav.navigate(Routes.IMPORT) },
            )
        }
        composable(Routes.PROFILE) {
            ProfileScreen(repository, profile = profile, isSetup = false, onBack = { nav.popBackStack() })
        }
        composable(Routes.IMPORT) {
            ImportExercisesScreen(repository, onBack = { nav.popBackStack() })
        }
        composable(Routes.NEW_WORKOUT) {
            WorkoutEditorScreen(
                repository = repository,
                onBack = { nav.popBackStack() },
                onSaved = { nav.popBackStack(Routes.DASHBOARD, inclusive = false) },
                onStarted = { nav.openCurrentWorkout(it, prompt = true) },
            )
        }
        composable(
            Routes.CURRENT,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("prompt") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            CurrentWorkoutScreen(
                repository = repository,
                workoutId = entry.arguments?.getString("id").orEmpty(),
                showStartPrompt = entry.arguments?.getBoolean("prompt") ?: false,
                onExit = { nav.popBackStack(Routes.DASHBOARD, inclusive = false) },
            )
        }
    }
}
