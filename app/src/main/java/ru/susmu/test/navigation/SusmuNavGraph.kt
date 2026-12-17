package ru.susmu.test.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ru.susmu.test.feature.admin.AdminHomeScreen
import ru.susmu.test.feature.editor.importpreview.ImportPreviewScreen
import ru.susmu.test.feature.editor.library.TestLibraryScreen
import ru.susmu.test.feature.editor.questionedit.QuestionEditScreen
import ru.susmu.test.feature.editor.testeditor.TestEditorScreen
import ru.susmu.test.feature.role.RoleSelectionScreen
import ru.susmu.test.feature.student.StudentHomeScreen

object Routes {
    const val ROLE_SELECTION = "role_selection"
    const val STUDENT_HOME = "student_home"
    const val ADMIN_HOME = "admin_home"
    const val EDITOR_LIBRARY = "editor_library"
    const val IMPORT_PREVIEW = "import_preview"
    const val TEST_EDITOR = "test_editor/{testId}"
    const val QUESTION_EDIT = "question_edit/{testId}?questionId={questionId}"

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
                onOpenEditor = { navController.navigate(Routes.EDITOR_LIBRARY) }
            )
        }
        composable(Routes.EDITOR_LIBRARY) {
            TestLibraryScreen(
                onBack = { navController.popBackStack() },
                onOpenTest = { testId -> navController.navigate(Routes.testEditor(testId)) },
                onConductTest = { navController.popBackStack(Routes.ADMIN_HOME, inclusive = false) },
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
