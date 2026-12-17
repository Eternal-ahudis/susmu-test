package ru.susmu.test.core.storage.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room-сущность тестового документа.
 */
@Entity(tableName = "tests")
data class TestEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val subject: String,
    val description: String,
    val settingsJson: String,
    val createdAt: Long,
    val updatedAt: Long,
    val validQuestionCount: Int,
    val invalidQuestionCount: Int
)
