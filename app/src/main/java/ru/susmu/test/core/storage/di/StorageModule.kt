package ru.susmu.test.core.storage.di

import androidx.room.Room
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import ru.susmu.test.core.storage.MtestArchiveManager
import ru.susmu.test.core.storage.SharedPreferencesTeacherPinStore
import ru.susmu.test.core.storage.SharedPreferencesThemePreferenceStore
import ru.susmu.test.core.storage.TeacherPinStore
import ru.susmu.test.core.storage.ThemePreferenceStore
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.db.SusmuDatabase
import ru.susmu.test.core.storage.exporter.MoodleXmlExporter
import ru.susmu.test.core.storage.exporter.TxtTestExporter
import ru.susmu.test.core.storage.importer.AiFallbackTestParser
import ru.susmu.test.core.storage.importer.CsvTestImporter
import ru.susmu.test.core.storage.importer.DocxTestImporter
import ru.susmu.test.core.storage.importer.HeuristicTextTestParser
import ru.susmu.test.core.storage.importer.JsonTestImporter
import ru.susmu.test.core.storage.importer.MoodleXmlImporter
import ru.susmu.test.core.storage.importer.MtestImporter
import ru.susmu.test.core.storage.importer.MtfImporter
import ru.susmu.test.core.storage.importer.NoOpAiFallbackTestParser
import ru.susmu.test.core.storage.importer.PdfTestImporter
import ru.susmu.test.core.storage.importer.TxtTestImporter
import ru.susmu.test.core.storage.importer.UniversalTestImporter
import ru.susmu.test.core.storage.mapper.StorageMappers
import ru.susmu.test.core.storage.repository.SessionRepository
import ru.susmu.test.core.storage.repository.TestRepository

/**
 * Koin-модуль локального хранилища: JSON, Room БД, DAO, мапперы, упаковщик `.mtest`,
 * конвейер импорта, экспортёры и репозитории.
 */
val storageModule = module {
    single {
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    single {
        Room.databaseBuilder(
            androidContext(),
            SusmuDatabase::class.java,
            "susmu_test.db"
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    single { get<SusmuDatabase>().testDao() }
    single { get<SusmuDatabase>().questionDao() }
    single { get<SusmuDatabase>().examSessionDao() }
    single { get<SusmuDatabase>().attemptDao() }

    single { StorageMappers(json = get()) }
    single { MtestArchiveManager(json = get()) }
    single { TestMediaStorage(context = androidContext()) }
    single<TeacherPinStore> { SharedPreferencesTeacherPinStore(context = androidContext()) }
    single<ThemePreferenceStore> { SharedPreferencesThemePreferenceStore(context = androidContext()) }

    // Конвейер импорта и парсеры
    single<AiFallbackTestParser> { NoOpAiFallbackTestParser() }
    single { HeuristicTextTestParser(aiFallbackParser = get()) }
    single { MtestImporter(archiveManager = get(), validator = get()) }
    single { MtfImporter(validator = get()) }
    single { JsonTestImporter(json = get(), validator = get()) }
    single { MoodleXmlImporter(validator = get()) }
    single { CsvTestImporter(validator = get()) }
    single { TxtTestImporter(heuristicParser = get(), validator = get()) }
    single { DocxTestImporter(heuristicParser = get(), validator = get()) }
    single { PdfTestImporter(heuristicParser = get(), validator = get()) }

    single {
        UniversalTestImporter(
            importers = listOf(
                get<MtestImporter>(),
                get<MtfImporter>(),
                get<JsonTestImporter>(),
                get<MoodleXmlImporter>(),
                get<CsvTestImporter>(),
                get<DocxTestImporter>(),
                get<PdfTestImporter>(),
                get<TxtTestImporter>()
            ),
            validator = get()
        )
    }

    // Экспортёры
    single { MoodleXmlExporter() }
    single { TxtTestExporter() }

    single {
        TestRepository(
            testDao = get(),
            questionDao = get(),
            questionValidator = get(),
            mappers = get()
        )
    }

    single {
        SessionRepository(
            examSessionDao = get(),
            attemptDao = get(),
            mappers = get()
        )
    }
}
