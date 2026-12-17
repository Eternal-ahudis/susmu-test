package ru.susmu.test.core.storage.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room-сущность вопроса, привязанного к [TestEntity] каскадным удалением.
 */
@Entity(
    tableName = "questions",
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
        Index(value = ["testId", "orderIndex"])
    ]
)
data class QuestionEntity(
    @PrimaryKey
    val id: String,
    val testId: String,
    val orderIndex: Int,
    val type: String,
    val text: String,
    val rephrasedVariantsJson: String,
    val mediaFileName: String?,
    val pool: String,
    val points: Int,
    val payloadJson: String,
    val isValid: Boolean,
    val validationErrorsJson: String
)
