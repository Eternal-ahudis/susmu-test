package ru.susmu.test.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ru.susmu.test.feature.admin.AdminHomeScreen
import ru.susmu.test.feature.editor.EditorHomeScreen
import ru.susmu.test.feature.role.RoleSelectionScreen
import ru.susmu.test.feature.student.StudentHomeScreen

object Routes {
    const val ROLE_SELECTION = "role_selection"
    const val STUDENT_HOME = "student_home"
    const val ADMIN_HOME = "admin_home"
    const val EDITOR_HOME = "editor_home"
}

@Composable
fun SusmuNavGraph(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = Routes.ROLE_SELECTION
    ) {
        composable(Routes.ROLE_SELECTION) {
            RoleSelectionScreen(
                onSelectStudent = { navController.navigate(Routes.STUDENT_HOME) },
                onSelectTeacher = { navController.navigate(Routes.ADMIN_HOME) }
            )
        }
        composable(Routes.STUDENT_HOME) {
            StudentHomeScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.ADMIN_HOME) {
            AdminHomeScreen(
                onBack = { navController.popBackStack() },
                onOpenEditor = { navController.navigate(Routes.EDITOR_HOME) }
            )
        }
        composable(Routes.EDITOR_HOME) {
            EditorHomeScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}
