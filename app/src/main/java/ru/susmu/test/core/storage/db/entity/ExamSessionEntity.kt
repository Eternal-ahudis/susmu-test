package ru.susmu.test.core.storage.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room-сущность экзаменационной или тренировочной сессии преподавателя.
 */
@Entity(
    tableName = "exam_sessions",
    foreignKeys = [
        ForeignKey(
            entity = TestEntity::class,
            parentColumns = ["id"],
            childColumns = ["testId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["testId"]),
        Index(value = ["isActive"])
    ]
)
data class ExamSessionEntity(
    @PrimaryKey
    val id: String,
    val testId: String,
    val mode: String,
    val pinCode: String?,
    val startedAt: Long,
    val finishedAt: Long?,
    val isActive: Boolean
)
