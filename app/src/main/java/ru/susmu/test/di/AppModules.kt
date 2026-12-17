package ru.susmu.test.di

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import ru.susmu.test.core.ai.AiAssistant
import ru.susmu.test.core.ai.NoOpAiAssistant
import ru.susmu.test.core.client.LocalTestClient
import ru.susmu.test.core.client.NsdDiscoveryManager
import ru.susmu.test.core.engine.AnswerChecker
import ru.susmu.test.core.engine.NumberAnswerMatcher
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.engine.RussianSnowballStemmer
import ru.susmu.test.core.engine.TestGrader
import ru.susmu.test.core.engine.TextAnswerMatcher
import ru.susmu.test.core.server.LocalTestServer
import ru.susmu.test.core.storage.di.storageModule
import ru.susmu.test.feature.admin.AdminHomeViewModel
import ru.susmu.test.feature.editor.EditorHomeViewModel
import ru.susmu.test.feature.role.RoleSelectionViewModel
import ru.susmu.test.feature.student.StudentHomeViewModel

val coreEngineModule = module {
    single { RussianSnowballStemmer() }
    single { TextAnswerMatcher(stemmer = get()) }
    single { NumberAnswerMatcher() }
    single { QuestionValidator() }
    single { AnswerChecker(textMatcher = get(), numberMatcher = get()) }
    single { TestGrader(answerChecker = get()) }
}

val coreNetworkModule = module {
    single { LocalTestServer(json = get()) }
    single { LocalTestClient(json = get()) }
    single { NsdDiscoveryManager(context = androidContext()) }
}

val coreAiModule = module {
    single<AiAssistant> { NoOpAiAssistant() }
}

val featureModule = module {
    viewModel { RoleSelectionViewModel(teacherPinStore = get()) }
    viewModel { StudentHomeViewModel(nsdDiscoveryManager = get(), testClient = get()) }
    viewModel { AdminHomeViewModel(localTestServer = get(), testRepository = get()) }
    viewModel { EditorHomeViewModel(testRepository = get()) }
}

val appModules = listOf(
    coreEngineModule,
    storageModule,
    coreNetworkModule,
    coreAiModule,
    featureModule
)
