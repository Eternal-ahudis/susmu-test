package ru.susmu.test.core.ui

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Автоматический аудит «анти-слопа» пользовательских строк в `res/values/strings.xml`
 * по правилам `UI_RULES.md`.
 */
class UiAntiSlopAuditTest {

    private val forbiddenPatterns = listOf(
        "JSON" to Regex("\\bjson\\b", RegexOption.IGNORE_CASE),
        "Ktor" to Regex("\\bktor\\b", RegexOption.IGNORE_CASE),
        "WebSocket" to Regex("\\bwebsocket\\b", RegexOption.IGNORE_CASE),
        "SQLite" to Regex("\\bsqlite\\b", RegexOption.IGNORE_CASE),
        "regex" to Regex("\\bregex\\b", RegexOption.IGNORE_CASE),
        "Левенштейн" to Regex("левенштейн\\p{L}*", RegexOption.IGNORE_CASE),
        "стеммер" to Regex("стеммер\\p{L}*", RegexOption.IGNORE_CASE),
        "валидатор" to Regex("валидатор\\p{L}*", RegexOption.IGNORE_CASE),
        "токен" to Regex("(?<!\\p{L})токен\\p{L}*", RegexOption.IGNORE_CASE),
        "порт" to Regex("(?<!\\p{L})порт(?:а|у|ом|е|ов|ы|ам|ами|ах)?(?!\\p{L})", RegexOption.IGNORE_CASE),
        "IP" to Regex("(?<!\\p{L})ip(?:\\s*[-–]?\\s*адрес\\p{L}*)?(?!\\p{L})", RegexOption.IGNORE_CASE),
        "осуществить" to Regex("осуществ\\p{L}*", RegexOption.IGNORE_CASE),
        "данный функционал" to Regex("данн\\p{L}*\\s+функционал\\p{L}*", RegexOption.IGNORE_CASE),
        "функционал" to Regex("(?<!\\p{L})функционал\\p{L}*", RegexOption.IGNORE_CASE)
    )

    @Test
    fun `strings xml contains no technical jargon, slop, or emojis`() {
        val candidates = listOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml")
        )
        val stringsFile = candidates.firstOrNull { it.isFile }
            ?: error("Не найден файл strings.xml ни по одному из путей: ${candidates.map { it.absolutePath }}")

        val doc = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(stringsFile)
        val nodeList = doc.getElementsByTagName("string")
        assertTrue(nodeList.length > 0, "strings.xml не содержит ни одной строки")

        val violations = mutableListOf<String>()

        for (i in 0 until nodeList.length) {
            val element = nodeList.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            val text = element.textContent.orEmpty()

            forbiddenPatterns.forEach { (label, regex) ->
                if (regex.containsMatchIn(text)) {
                    violations += "$name -> запрещённый термин [$label]: \"$text\""
                }
            }

            val hasEmoji = text.codePoints().anyMatch { cp ->
                cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF
            }
            if (hasEmoji) {
                violations += "$name -> обнаружен эмодзи в строке: \"$text\""
            }
        }

        assertTrue(
            violations.isEmpty(),
            "Найдены нарушения UI_RULES.md в strings.xml:\n" + violations.joinToString("\n")
        )
    }
}
