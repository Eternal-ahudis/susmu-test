package ru.susmu.test.core.storage.di

import androidx.room.Room
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import ru.susmu.test.core.storage.MtestArchiveManager
import ru.susmu.test.core.storage.db.SusmuDatabase
import ru.susmu.test.core.storage.importer.JsonTestImporter
import ru.susmu.test.core.storage.importer.TestImporter
import ru.susmu.test.core.storage.mapper.StorageMappers
import ru.susmu.test.core.storage.repository.SessionRepository
import ru.susmu.test.core.storage.repository.TestRepository

/**
 * Koin-модуль локального хранилища: JSON, Room БД, DAO, мапперы, упаковщик `.mtest` и репозитории.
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
    single<TestImporter> { JsonTestImporter(json = get()) }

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
