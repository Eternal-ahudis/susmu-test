package ru.susmu.test.feature.admin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.model.AttemptResult
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.storage.mapper.AttemptRecord
import ru.susmu.test.feature.admin.report.SessionReportExporter
import java.nio.charset.StandardCharsets

class SessionReportExporterTest {

    private val exporter = SessionReportExporter()

    @Test
    fun `exports UTF-8 with BOM and exact Excel CSV columns`() {
        val records = listOf(
            AttemptRecord(
                sessionId = "s1",
                clientPlatform = ClientPlatform.ANDROID_APK,
                result = AttemptResult(
                    attemptId = "a1",
                    testId = "t1",
                    studentName = "Иванов И.И.",
                    studentGroup = "201",
                    startedAt = 0L,
                    finishedAt = 600_000L, // 10.0 мин
                    earnedPoints = 9,
                    maxPoints = 10,
                    percentage = 90.0,
                    grade = 5,
                    passed = true,
                    questionResults = emptyList(),
                    violations = emptyList()
                )
            ),
            AttemptRecord(
                sessionId = "s1",
                clientPlatform = ClientPlatform.WEB_IOS,
                result = AttemptResult(
                    attemptId = "a2",
                    testId = "t1",
                    studentName = "Петрова; Анна",
                    studentGroup = "202",
                    startedAt = 0L,
                    finishedAt = 90_000L, // 1.5 мин
                    earnedPoints = 6,
                    maxPoints = 10,
                    percentage = 60.0,
                    grade = 3,
                    passed = true,
                    questionResults = emptyList(),
                    violations = listOf(ViolationEvent(ViolationType.TAB_SWITCHED, 30_000L, 1))
                )
            )
        )

        val bytes = exporter.formatCsvBytes(records)
        assertEquals(0xEF.toByte(), bytes[0])
        assertEquals(0xBB.toByte(), bytes[1])
        assertEquals(0xBF.toByte(), bytes[2])

        val csvText = String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        val lines = csvText.trim().lines()
        assertEquals(3, lines.size)
        assertEquals(
            "ФИО;Группа;Устройство;Баллы;Макс. баллы;Процент;Оценка;Время (мин);Нарушения",
            lines[0]
        )
        assertEquals("Иванов И.И.;201;Приложение;9;10;90.0;5;10.0;0", lines[1])
        assertTrue(lines[2].startsWith("\"Петрова; Анна\";202;Браузер;6;10;60.0;3;1.5;1"))
    }
}
