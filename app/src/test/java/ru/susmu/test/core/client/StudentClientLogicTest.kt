package ru.susmu.test.core.client

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.model.api.SubmittedAnswerDto
import ru.susmu.test.feature.student.AttemptDraftSnapshot
import ru.susmu.test.feature.student.AttemptDraftStore
import ru.susmu.test.feature.student.QrJoinPayload
import java.io.File

class StudentClientLogicTest {

    @Test
    fun `parses QR join URL with pin and bare host URL`() {
        val full = QrJoinPayload.parse("http://192.168.43.1:8080/?pin=4567")
        assertNotNull(full)
        assertEquals("http://192.168.43.1:8080", full!!.baseUrl)
        assertEquals("4567", full.pinCode)

        val bare = QrJoinPayload.parse("http://192.168.1.25:8081/")
        assertNotNull(bare)
        assertEquals("http://192.168.1.25:8081", bare!!.baseUrl)
        assertNull(bare.pinCode)

        assertNull(QrJoinPayload.parse("not-a-url"))
    }

    @Test
    fun `AttemptDraftStore persists and restores answers and violations across rotation`(@TempDir tempDir: File) {
        val store = AttemptDraftStore(tempDir)
        val snapshot = AttemptDraftSnapshot(
            attemptId = "att_42",
            currentQuestionIndex = 2,
            answers = listOf(
                SubmittedAnswerDto("q1", selectedOptionIds = listOf("a")),
                SubmittedAnswerDto("q2", textAnswer = "аорта"),
                SubmittedAnswerDto("q3", matchedPairs = mapOf("m1" to "m2"))
            ),
            violations = listOf(
                ViolationEvent(ViolationType.FOCUS_LOST, 123456L, 1)
            )
        )

        store.saveDraft(snapshot)
        val restored = store.loadDraft("att_42")
        assertEquals(snapshot, restored)

        store.deleteDraft("att_42")
        assertNull(store.loadDraft("att_42"))
    }
}
