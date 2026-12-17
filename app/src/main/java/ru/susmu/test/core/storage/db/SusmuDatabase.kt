package ru.susmu.test.core.storage.db

import androidx.room.Database
import androidx.room.RoomDatabase
import ru.susmu.test.core.storage.db.dao.AttemptDao
import ru.susmu.test.core.storage.db.dao.ExamSessionDao
import ru.susmu.test.core.storage.db.dao.QuestionDao
import ru.susmu.test.core.storage.db.dao.TestDao
import ru.susmu.test.core.storage.db.entity.AttemptEntity
import ru.susmu.test.core.storage.db.entity.ExamSessionEntity
import ru.susmu.test.core.storage.db.entity.QuestionEntity
import ru.susmu.test.core.storage.db.entity.TestEntity

/**
 * Локальная база данных приложения на базе Room.
 */
@Database(
    entities = [
        TestEntity::class,
        QuestionEntity::class,
        ExamSessionEntity::class,
        AttemptEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SusmuDatabase : RoomDatabase() {
    abstract fun testDao(): TestDao
    abstract fun questionDao(): QuestionDao
    abstract fun examSessionDao(): ExamSessionDao
    abstract fun attemptDao(): AttemptDao
}
