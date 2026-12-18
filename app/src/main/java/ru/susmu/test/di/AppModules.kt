package ru.susmu.test.di

import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.worker
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import ru.susmu.test.core.ai.AiAssistant
import ru.susmu.test.core.ai.NoOpAiAssistant
import ru.susmu.test.core.client.NsdDiscoveryManager
import ru.susmu.test.core.client.PendingSubmissionWorker
import ru.susmu.test.core.client.StudentApiClient
import ru.susmu.test.core.engine.AnswerChecker
import ru.susmu.test.core.engine.NumberAnswerMatcher
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.engine.RussianSnowballStemmer
import ru.susmu.test.core.engine.TestGrader
import ru.susmu.test.core.engine.TextAnswerMatcher
import ru.susmu.test.core.server.AndroidWebAssetProvider
import ru.susmu.test.core.server.ExamSessionController
import ru.susmu.test.core.server.LocalTestServer
import ru.susmu.test.core.server.NsdServiceRegistrar
import ru.susmu.test.core.server.WebAssetProvider
import ru.susmu.test.core.storage.di.storageModule
import ru.susmu.test.feature.admin.AdminHomeViewModel
import ru.susmu.test.feature.admin.dashboard.HostDashboardViewModel
import ru.susmu.test.feature.admin.history.SessionHistoryViewModel
import ru.susmu.test.feature.admin.report.SessionReportExporter
import ru.susmu.test.feature.editor.PendingImportHolder
import ru.susmu.test.feature.editor.importpreview.ImportPreviewViewModel
import ru.susmu.test.feature.editor.library.TestLibraryViewModel
import ru.susmu.test.feature.editor.questionedit.QuestionEditViewModel
import ru.susmu.test.feature.editor.testeditor.TestEditorViewModel
import ru.susmu.test.feature.role.RoleSelectionViewModel
import ru.susmu.test.feature.student.ActiveStudentSessionHolder
import ru.susmu.test.feature.student.StudentHomeViewModel
import ru.susmu.test.feature.student.join.JoinExamViewModel
import ru.susmu.test.feature.student.runner.TestRunnerViewModel
import ru.susmu.test.feature.student.security.ExamSecurityManager

val coreEngineModule = module {
    single { RussianSnowballStemmer() }
    single { TextAnswerMatcher(stemmer = get()) }
    single { NumberAnswerMatcher() }
    single { QuestionValidator() }
    single { AnswerChecker(textMatcher = get(), numberMatcher = get()) }
    single { TestGrader(answerChecker = get()) }
}

val coreNetworkModule = module {
    single<WebAssetProvider> { AndroidWebAssetProvider(context = androidContext()) }
    single { NsdServiceRegistrar(context = androidContext()) }
    single {
        ExamSessionController(
            questionValidator = get(),
            testGrader = get(),
            testRepository = get(),
            sessionRepository = get(),
            json = get()
        )
    }
    single {
        LocalTestServer(
            controller = get(),
            json = get(),
            webAssetProvider = get()
        )
    }
    single { StudentApiClient(json = get()) }
    single { NsdDiscoveryManager(context = androidContext()) }
    worker { PendingSubmissionWorker(appContext = get(), params = get()) }
}

val coreAiModule = module {
    single<AiAssistant> { NoOpAiAssistant() }
}

val featureModule = module {
    single { PendingImportHolder() }
    single { SessionReportExporter() }
    single { ExamSecurityManager() }
    single { ActiveStudentSessionHolder() }

    viewModel { RoleSelectionViewModel(teacherPinStore = get()) }

    viewModel {
        StudentHomeViewModel(
            context = androidContext(),
            testRepository = get(),
            universalImporter = get(),
            mediaStorage = get(),
            questionValidator = get(),
            sessionHolder = get()
        )
    }
    viewModel {
        JoinExamViewModel(
            context = androidContext(),
            nsdDiscoveryManager = get(),
            apiClient = get(),
            sessionHolder = get()
        )
    }
    viewModel {
        TestRunnerViewModel(
            context = androidContext(),
            sessionHolder = get(),
            apiClient = get(),
            answerChecker = get(),
            testGrader = get(),
            json = get()
        )
    }

    viewModel { (conductTestId: String?) ->
        AdminHomeViewModel(
            initialConductTestId = conductTestId,
            examSessionController = get(),
            testRepository = get()
        )
    }
    viewModel {
        HostDashboardViewModel(
            controller = get(),
            sessionRepository = get(),
            reportExporter = get()
        )
    }
    viewModel {
        SessionHistoryViewModel(
            sessionRepository = get(),
            testRepository = get(),
            reportExporter = get()
        )
    }

    viewModel {
        TestLibraryViewModel(
            context = androidContext(),
            testRepository = get(),
            mediaStorage = get(),
            archiveManager = get(),
            moodleXmlExporter = get(),
            txtTestExporter = get(),
            pendingImportHolder = get()
        )
    }
    viewModel {
        ImportPreviewViewModel(
            context = androidContext(),
            universalImporter = get(),
            aiFallbackParser = get(),
            testRepository = get(),
            mediaStorage = get(),
            questionValidator = get(),
            pendingImportHolder = get()
        )
    }
    viewModel { (testId: String) ->
        TestEditorViewModel(
            testId = testId,
            context = androidContext(),
            testRepository = get(),
            mediaStorage = get()
        )
    }
    viewModel { (testId: String, questionId: String?) ->
        QuestionEditViewModel(
            testId = testId,
            questionId = questionId,
            testRepository = get(),
            questionValidator = get(),
            mediaStorage = get()
        )
    }
}

val appModules = listOf(
    coreEngineModule,
    storageModule,
    coreNetworkModule,
    coreAiModule,
    featureModule
)
