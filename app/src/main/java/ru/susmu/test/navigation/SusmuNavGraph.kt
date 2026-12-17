package ru.susmu.test.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.koin.compose.koinInject
import ru.susmu.test.feature.admin.AdminHomeScreen
import ru.susmu.test.feature.admin.dashboard.HostDashboardScreen
import ru.susmu.test.feature.admin.history.SessionHistoryScreen
import ru.susmu.test.feature.editor.importpreview.ImportPreviewScreen
import ru.susmu.test.feature.editor.library.TestLibraryScreen
import ru.susmu.test.feature.editor.questionedit.QuestionEditScreen
import ru.susmu.test.feature.editor.testeditor.TestEditorScreen
import ru.susmu.test.feature.role.RoleSelectionScreen
import ru.susmu.test.feature.student.ActiveStudentSessionHolder
import ru.susmu.test.feature.student.StudentHomeScreen
import ru.susmu.test.feature.student.join.JoinExamScreen
import ru.susmu.test.feature.student.result.TestResultScreen
import ru.susmu.test.feature.student.runner.TestRunnerScreen

object Routes {
    const val ROLE_SELECTION = "role_selection"
    const val STUDENT_HOME = "student_home"
    const val STUDENT_JOIN = "student_join"
    const val STUDENT_RUNNER = "student_runner"
    const val STUDENT_RESULT = "student_result"
    const val ADMIN_HOME = "admin_home?conductTestId={conductTestId}"
    const val HOST_DASHBOARD = "host_dashboard"
    const val SESSION_HISTORY = "session_history"
    const val EDITOR_LIBRARY = "editor_library"
    const val IMPORT_PREVIEW = "import_preview"
    const val TEST_EDITOR = "test_editor/{testId}"
    const val QUESTION_EDIT = "question_edit/{testId}?questionId={questionId}"

    fun adminHome(conductTestId: String? = null): String {
        return if (conductTestId != null) {
            "admin_home?conductTestId=${Uri.encode(conductTestId)}"
        } else {
            "admin_home"
        }
    }

    fun testEditor(testId: String): String = "test_editor/${Uri.encode(testId)}"

    fun questionEdit(testId: String, questionId: String? = null): String {
        val encodedTestId = Uri.encode(testId)
        return if (questionId != null) {
            "question_edit/$encodedTestId?questionId=${Uri.encode(questionId)}"
        } else {
            "question_edit/$encodedTestId"
        }
    }
}

@Composable
fun SusmuNavGraph(
    navController: NavHostController = rememberNavController(),
    studentSessionHolder: ActiveStudentSessionHolder = koinInject()
) {
    val pendingExternalUri by studentSessionHolder.pendingExternalMtestUri.collectAsStateWithLifecycle()

    LaunchedEffect(pendingExternalUri) {
        if (pendingExternalUri != null && navController.currentDestination?.route != Routes.STUDENT_HOME) {
            navController.navigate(Routes.STUDENT_HOME) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.ROLE_SELECTION
    ) {
        composable(Routes.ROLE_SELECTION) {
            RoleSelectionScreen(
                onSelectStudent = { navController.navigate(Routes.STUDENT_HOME) },
                onSelectTeacher = { navController.navigate(Routes.adminHome()) }
            )
        }
        composable(Routes.STUDENT_HOME) {
            StudentHomeScreen(
                onBack = { navController.popBackStack() },
                onConnectExam = { navController.navigate(Routes.STUDENT_JOIN) },
                onStartPracticeRunner = {
                    navController.navigate(Routes.STUDENT_RUNNER) {
                        launchSingleTop = true
                    }
                }
            )
        }
        composable(Routes.STUDENT_JOIN) {
            JoinExamScreen(
                onBack = { navController.popBackStack() },
                onConnected = {
                    navController.navigate(Routes.STUDENT_RUNNER) {
                        popUpTo(Routes.STUDENT_JOIN) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.STUDENT_RUNNER) {
            TestRunnerScreen(
                onFinished = {
                    navController.navigate(Routes.STUDENT_RESULT) {
                        popUpTo(Routes.STUDENT_RUNNER) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.STUDENT_RESULT) {
            TestResultScreen(
                onDone = {
                    navController.popBackStack(Routes.STUDENT_HOME, inclusive = false)
                }
            )
        }
        composable(
            route = Routes.ADMIN_HOME,
            arguments = listOf(
                navArgument("conductTestId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            val conductTestId = entry.arguments?.getString("conductTestId")
            AdminHomeScreen(
                conductTestId = conductTestId,
                onBack = { navController.popBackStack() },
                onOpenLibrary = { navController.navigate(Routes.EDITOR_LIBRARY) },
                onOpenHistory = { navController.navigate(Routes.SESSION_HISTORY) },
                onOpenDashboard = { navController.navigate(Routes.HOST_DASHBOARD) },
                onFixTestErrors = { testId -> navController.navigate(Routes.testEditor(testId)) }
            )
        }
        composable(Routes.HOST_DASHBOARD) {
            HostDashboardScreen(
                onBack = { navController.popBackStack() },
                onFinished = { navController.popBackStack() }
            )
        }
        composable(Routes.SESSION_HISTORY) {
            SessionHistoryScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.EDITOR_LIBRARY) {
            TestLibraryScreen(
                onBack = { navController.popBackStack() },
                onOpenTest = { testId -> navController.navigate(Routes.testEditor(testId)) },
                onConductTest = { testId ->
                    navController.navigate(Routes.adminHome(testId)) {
                        popUpTo(Routes.ADMIN_HOME) { inclusive = true }
                    }
                },
                onOpenImportPreview = { navController.navigate(Routes.IMPORT_PREVIEW) }
            )
        }
        composable(Routes.IMPORT_PREVIEW) {
            ImportPreviewScreen(
                onBack = { navController.popBackStack() },
                onSaved = { testId ->
                    navController.navigate(Routes.testEditor(testId)) {
                        popUpTo(Routes.IMPORT_PREVIEW) { inclusive = true }
                    }
                }
            )
        }
        composable(
            route = Routes.TEST_EDITOR,
            arguments = listOf(navArgument("testId") { type = NavType.StringType })
        ) { entry ->
            val testId = entry.arguments?.getString("testId").orEmpty()
            TestEditorScreen(
                testId = testId,
                onBack = { navController.popBackStack() },
                onAddQuestion = { navController.navigate(Routes.questionEdit(testId, null)) },
                onEditQuestion = { qId -> navController.navigate(Routes.questionEdit(testId, qId)) },
                onOpenPracticeCopy = { copyId -> navController.navigate(Routes.testEditor(copyId)) }
            )
        }
        composable(
            route = Routes.QUESTION_EDIT,
            arguments = listOf(
                navArgument("testId") { type = NavType.StringType },
                navArgument("questionId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            val testId = entry.arguments?.getString("testId").orEmpty()
            val questionId = entry.arguments?.getString("questionId")
            QuestionEditScreen(
                testId = testId,
                questionId = questionId,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
