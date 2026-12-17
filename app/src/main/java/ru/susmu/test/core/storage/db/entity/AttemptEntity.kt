package ru.susmu.test.core.storage.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room-сущность попытки прохождения теста студентом.
 */
@Entity(
    tableName = "attempts",
    foreignKeys = [
        ForeignKey(
            entity = ExamSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sessionId"])
    ]
)
data class AttemptEntity(
    @PrimaryKey
    val id: String,
    val sessionId: String,
    val studentName: String,
    val studentGroup: String,
    val clientPlatform: String,
    val startedAt: Long,
    val finishedAt: Long,
    val score: Int,
    val maxScore: Int,
    val grade: Int,
    val answersJson: String,
    val violationsJson: String,
    val needsManualReview: Boolean
)
