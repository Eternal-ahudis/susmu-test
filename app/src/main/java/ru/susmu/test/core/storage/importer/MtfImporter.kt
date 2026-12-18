package ru.susmu.test.core.storage.importer

import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.GradeScale
import ru.susmu.test.core.model.MatchingPair
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.TestSettings
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Нативный импортёр файлов тестов `.mtf` (MyTestX 10.x) на чистом Kotlin/JVM
 * без использования внешних бинарников.
 */
class MtfImporter(
    private val validator: QuestionValidator = QuestionValidator()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean {
        return extension.equals("mtf", ignoreCase = true)
    }

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport {
        val raw = inputStream.readBytes()
        if (raw.size < HEADER_MAGIC_BYTES + 8) {
            throw IllegalArgumentException("Файл повреждён или слишком мал для формата MyTestX (.mtf)")
        }

        val decrypted = MtfCrypto.decrypt(raw)
        val magic = String(decrypted, 0, HEADER_MAGIC_BYTES, StandardCharsets.UTF_16LE)
        if (magic != MAGIC_HEADER) {
            throw IllegalArgumentException("Неверная сигнатура файла MyTestX (.mtf)")
        }

        val headerBuf = ByteBuffer.wrap(decrypted).order(ByteOrder.LITTLE_ENDIAN)
        headerBuf.position(HEADER_MAGIC_BYTES)
        val versionLen = headerBuf.int
        if (versionLen !in 1..64 || HEADER_MAGIC_BYTES + 4 + versionLen * 2 >= decrypted.size) {
            throw IllegalArgumentException("Некорректный заголовок версии файла MyTestX")
        }

        val verBytes = ByteArray(versionLen * 2)
        headerBuf.get(verBytes)
        val formatVersion = String(verBytes, StandardCharsets.UTF_16LE)

        val warnings = mutableListOf<String>()
        if (!formatVersion.startsWith("10.")) {
            warnings += "Нестандартная версия файла ($formatVersion), выполнена попытка совместимого чтения"
        }

        val zlibStart = headerBuf.position()
        val inflated = inflateZlib(decrypted, zlibStart, decrypted.size - zlibStart)
        val reader = MtfBinaryReader(inflated)

        // 1. Заголовок TTest
        val title = cleanText(reader.readUtf16String())
        reader.readUtf16String() // author
        reader.readUtf16String() // field18
        val description = cleanText(reader.readUtf16String())
        reader.readUtf16String() // email
        reader.readUInt8()
        reader.readUtf16String() // field24
        reader.readUInt8()
        reader.readUInt8()
        reader.readInt32()
        reader.readInt32()
        reader.readInt32()
        repeat(12) { reader.readUInt8() }
        reader.readInt32()
        reader.readInt32()
        reader.readInt32()
        reader.readDouble()
        reader.readDouble()

        val passwordEdit = reader.readUtf16String()
        reader.readUtf16String() // passwordOpen
        reader.readUtf16String() // passwordRun
        reader.readUtf16String() // passwordRes

        if (passwordEdit.isNotEmpty()) {
            throw IllegalArgumentException(
                "Файл защищён паролем редактирования MyTestX. Снимите пароль в исходной программе перед импортом."
            )
        }

        val critCount = reader.readInt32()
        val criteriaByGrade = mutableMapOf<Int, Int>()
        if (critCount in 0..100) {
            repeat(critCount) {
                val gradeVal = reader.readInt32()
                val minPercent = reader.readInt32()
                reader.readUtf16String() // label
                if (gradeVal in 2..5 && minPercent in 0..100) {
                    criteriaByGrade[gradeVal] = minPercent
                }
            }
        }

        reader.readUInt8()
        reader.readDouble()
        reader.readDouble()
        reader.readUtf16String()

        val extraCount = reader.readInt32()
        if (extraCount in 0..500) {
            repeat(extraCount) {
                reader.readInt32()
                reader.readUtf16String()
                reader.readUtf16String()
                reader.readInt32()
                reader.readUInt8()
            }
        }

        reader.readUInt8()
        repeat(5) {
            reader.readInt32()
            reader.readUInt8()
        }

        // 2. Список заданий TTask
        val taskCount = reader.readInt32()
        if (taskCount < 0 || taskCount > 50_000) {
            throw IllegalArgumentException("Некорректное количество вопросов в файле: $taskCount")
        }

        val parsedTasks = mutableListOf<ParsedMtfTask>()
        for (index in 0 until taskCount) {
            val taskType = reader.readUInt8()
            val textCount = reader.readInt32()
            val textParts = (0 until textCount).map { cleanText(reader.readUtf16String()) }
            val imageRef = reader.readUtf16String().trim()
            reader.readUtf16String() // mediaRef (audio/video)
            val score = reader.readInt32().coerceAtLeast(1)
            reader.readInt32() // timeLimit
            val prologue = cleanText(reader.readUtf16String())
            reader.readUtf16String() // promptText
            reader.readInt32() // scorePenalty
            val explanation = cleanText(reader.readUtf16String())
            reader.readInt32() // groupIndex
            reader.readUInt8() // isAllowRandom

            var variants = emptyList<String>()
            var answers = emptyList<Int>()
            var variants2 = emptyList<String>()
            var numberRanges = emptyList<NumberRange>()
            var textAnswer = ""

            when (taskType) {
                in 1..5 -> {
                    val vCount = reader.readInt32()
                    variants = (0 until vCount).map { cleanText(reader.readUtf16String()) }
                    val aCount = reader.readInt32()
                    answers = (0 until aCount).map { reader.readInt32() }
                    if (taskType == TASK_TYPE_COLLATION) {
                        val v2Count = reader.readInt32()
                        variants2 = (0 until v2Count).map { cleanText(reader.readUtf16String()) }
                    }
                }
                TASK_TYPE_ENTER_NUM -> {
                    val numCount = reader.readUInt8()
                    numberRanges = (0 until numCount).map {
                        val minVal = reader.readDouble()
                        val maxVal = reader.readDouble()
                        reader.readUtf16String() // label
                        NumberRange(
                            min = minOf(minVal, maxVal),
                            max = maxOf(minVal, maxVal)
                        )
                    }
                    reader.readUInt8()
                }
                TASK_TYPE_ENTER_TEXT -> {
                    textAnswer = cleanText(reader.readUtf16String())
                    reader.readUInt8()
                    reader.readUInt8()
                }
                TASK_TYPE_IMAGE_POINT -> {
                    val polyCount = reader.readInt32()
                    repeat(polyCount) {
                        val pts = reader.readInt32()
                        reader.skip(pts * 8)
                    }
                }
                TASK_TYPE_WORD -> {
                    reader.readUtf16String()
                }
            }

            // Завершающие байты TTask
            reader.readInt32()
            reader.readUInt8()

            val combinedPrompt = buildList {
                if (prologue.isNotBlank()) add(prologue)
                addAll(textParts.filter { it.isNotBlank() })
            }.joinToString("\n").trim()

            parsedTasks += ParsedMtfTask(
                number = index + 1,
                taskType = taskType,
                questionText = combinedPrompt,
                imageFileName = imageRef.takeIf { it.isNotEmpty() },
                score = score,
                explanation = explanation.takeIf { it.isNotBlank() },
                variants = variants,
                answers = answers,
                variants2 = variants2,
                numberRanges = numberRanges,
                textAnswer = textAnswer
            )
        }

        // 3. Встроенные медиафайлы (если присутствуют в потоке)
        val savedMediaByOriginalName = mutableMapOf<String, String>()
        if (reader.remaining() >= 4) {
            val fileCount = reader.readInt32()
            if (fileCount in 1..10_000) {
                repeat(fileCount) {
                    val originalName = reader.readUtf16String()
                    val fileSize = reader.readInt32()
                    if (fileSize in 0..reader.remaining()) {
                        val fileBytes = reader.readBytes(fileSize)
                        if (originalName.isNotBlank() && fileBytes.isNotEmpty()) {
                            val savedName = ImportMediaHelper.saveMediaBytes(
                                mediaDir = mediaDir,
                                suggestedName = originalName,
                                bytes = fileBytes
                            )
                            val key = originalName.substringAfterLast('/').substringAfterLast('\\')
                            savedMediaByOriginalName[originalName] = savedName
                            savedMediaByOriginalName[key] = savedName
                        }
                    }
                }
            }
        }

        // 4. Преобразование в доменные модели Question
        val questions = mutableListOf<Question>()
        for (task in parsedTasks) {
            val mediaName = task.imageFileName?.let { rawRef ->
                savedMediaByOriginalName[rawRef]
                    ?: savedMediaByOriginalName[rawRef.substringAfterLast('/').substringAfterLast('\\')]
            }
            val qId = "q_${task.number}_${UUID.randomUUID().toString().take(6)}"

            when (task.taskType) {
                TASK_TYPE_SINGLE, TASK_TYPE_MULTIPLE -> {
                    val options = task.variants.mapIndexedNotNull { i, text ->
                        if (text.isBlank()) return@mapIndexedNotNull null
                        val isCorrect = task.answers.getOrElse(i) { 0 } > 0
                        AnswerOption(
                            id = "${qId}_opt_${i + 1}",
                            text = text,
                            isCorrect = isCorrect
                        )
                    }
                    val mappedType = if (task.taskType == TASK_TYPE_SINGLE) {
                        QuestionType.SINGLE_CHOICE
                    } else {
                        QuestionType.MULTIPLE_CHOICE
                    }
                    questions += Question(
                        id = qId,
                        type = mappedType,
                        text = task.questionText,
                        mediaFileName = mediaName,
                        pool = QuestionPool.BOTH,
                        points = task.score,
                        options = options,
                        explanation = task.explanation
                    )
                }

                TASK_TYPE_ORDER -> {
                    val indexed = task.variants.mapIndexedNotNull { i, text ->
                        if (text.isBlank()) return@mapIndexedNotNull null
                        val orderPos = task.answers.getOrElse(i) { i + 1 }
                        Triple(i, orderPos.takeIf { it > 0 } ?: (i + 1), text)
                    }.sortedBy { it.second }

                    val options = indexed.mapIndexed { idx, (_, _, text) ->
                        AnswerOption(
                            id = "${qId}_ord_${idx + 1}",
                            text = text,
                            isCorrect = true
                        )
                    }
                    questions += Question(
                        id = qId,
                        type = QuestionType.ORDERING,
                        text = task.questionText,
                        mediaFileName = mediaName,
                        pool = QuestionPool.BOTH,
                        points = task.score,
                        options = options,
                        explanation = task.explanation
                    )
                }

                TASK_TYPE_COLLATION -> {
                    val pairs = task.variants.mapIndexedNotNull { i, leftText ->
                        if (leftText.isBlank()) return@mapIndexedNotNull null
                        val targetIdx = task.answers.getOrElse(i) { 0 } - 1
                        val rightText = task.variants2.getOrNull(targetIdx).orEmpty()
                        if (rightText.isBlank()) return@mapIndexedNotNull null
                        MatchingPair(
                            id = "${qId}_pair_${i + 1}",
                            left = leftText,
                            right = rightText
                        )
                    }
                    questions += Question(
                        id = qId,
                        type = QuestionType.MATCHING,
                        text = task.questionText,
                        mediaFileName = mediaName,
                        pool = QuestionPool.BOTH,
                        points = task.score,
                        matchingPairs = pairs,
                        explanation = task.explanation
                    )
                }

                TASK_TYPE_TRUE_FALSE -> {
                    val activeEntries = task.variants.mapIndexedNotNull { i, text ->
                        if (text.isBlank()) return@mapIndexedNotNull null
                        Triple(i, text, task.answers.getOrElse(i) { 0 })
                    }
                    if (activeEntries.size == 1) {
                        val (_, statement, flag) = activeEntries.first()
                        val fullText = listOf(task.questionText, statement)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                        questions += Question(
                            id = qId,
                            type = QuestionType.SINGLE_CHOICE,
                            text = fullText,
                            mediaFileName = mediaName,
                            pool = QuestionPool.BOTH,
                            points = task.score,
                            options = listOf(
                                AnswerOption("${qId}_yes", "Верно", isCorrect = flag == 1),
                                AnswerOption("${qId}_no", "Неверно", isCorrect = flag == 2)
                            ),
                            explanation = task.explanation
                        )
                    } else {
                        val options = activeEntries.map { (i, text, flag) ->
                            AnswerOption(
                                id = "${qId}_tf_${i + 1}",
                                text = text,
                                isCorrect = flag == 1
                            )
                        }
                        questions += Question(
                            id = qId,
                            type = QuestionType.MULTIPLE_CHOICE,
                            text = task.questionText,
                            mediaFileName = mediaName,
                            pool = QuestionPool.BOTH,
                            points = task.score,
                            options = options,
                            explanation = task.explanation
                        )
                    }
                }

                TASK_TYPE_ENTER_NUM -> {
                    if (task.numberRanges.size > 1) {
                        warnings += "Вопрос ${task.number}: использован первый числовой диапазон из ${task.numberRanges.size}"
                    }
                    questions += Question(
                        id = qId,
                        type = QuestionType.NUMBER_INPUT,
                        text = task.questionText,
                        mediaFileName = mediaName,
                        pool = QuestionPool.BOTH,
                        points = task.score,
                        numberRange = task.numberRanges.firstOrNull(),
                        explanation = task.explanation
                    )
                }

                TASK_TYPE_ENTER_TEXT -> {
                    val answersList = task.textAnswer
                        .split(';', '\n')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    questions += Question(
                        id = qId,
                        type = QuestionType.TEXT_INPUT,
                        text = task.questionText,
                        mediaFileName = mediaName,
                        pool = QuestionPool.BOTH,
                        points = task.score,
                        correctTextAnswers = answersList,
                        explanation = task.explanation
                    )
                }

                else -> {
                    warnings += "Вопрос ${task.number} пропущен: неподдерживаемый тип задания (код ${task.taskType})"
                }
            }
        }

        val scale = resolveGradeScale(criteriaByGrade)
        val now = System.currentTimeMillis()
        val test = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = title.ifBlank { fileName.stripExtension() },
            subject = "Импортировано",
            description = description,
            settings = TestSettings(
                mode = TestMode.EXAM,
                gradeScale = scale
            ),
            questions = questions,
            createdAt = now,
            updatedAt = now
        )

        return buildImportReport(test = test, validator = validator, warnings = warnings)
    }

    private fun resolveGradeScale(criteria: Map<Int, Int>): GradeScale {
        val g5 = criteria[5]
        val g4 = criteria[4]
        val g3 = criteria[3]
        if (g5 != null && g4 != null && g3 != null && g5 > g4 && g4 > g3 && g3 > 0) {
            return GradeScale(grade5MinPercent = g5, grade4MinPercent = g4, grade3MinPercent = g3)
        }
        return GradeScale()
    }

    private fun inflateZlib(data: ByteArray, offset: Int, length: Int): ByteArray {
        val inflater = Inflater(false)
        return try {
            InflaterInputStream(ByteArrayInputStream(data, offset, length), inflater).use { it.readBytes() }
        } finally {
            inflater.end()
        }
    }

    private data class ParsedMtfTask(
        val number: Int,
        val taskType: Int,
        val questionText: String,
        val imageFileName: String?,
        val score: Int,
        val explanation: String?,
        val variants: List<String>,
        val answers: List<Int>,
        val variants2: List<String>,
        val numberRanges: List<NumberRange>,
        val textAnswer: String
    )

    private class MtfBinaryReader(private val data: ByteArray) {
        private var pos: Int = 0

        fun remaining(): Int = data.size - pos

        fun skip(bytes: Int) {
            require(bytes >= 0 && pos + bytes <= data.size) {
                "Выход за пределы потока при чтении ($bytes байт)"
            }
            pos += bytes
        }

        fun readUInt8(): Int {
            require(pos < data.size) { "Неожиданный конец потока данных" }
            return data[pos++].toInt() and 0xFF
        }

        fun readInt32(): Int {
            require(pos + 4 <= data.size) { "Неожиданный конец потока при чтении Int32" }
            val v = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).int
            pos += 4
            return v
        }

        fun readDouble(): Double {
            require(pos + 8 <= data.size) { "Неожиданный конец потока при чтении Double" }
            val v = ByteBuffer.wrap(data, pos, 8).order(ByteOrder.LITTLE_ENDIAN).double
            pos += 8
            return v
        }

        fun readBytes(count: Int): ByteArray {
            require(count >= 0 && pos + count <= data.size) { "Некорректный размер блока: $count" }
            val copy = data.copyOfRange(pos, pos + count)
            pos += count
            return copy
        }

        fun readUtf16String(): String {
            val charLen = readInt32()
            if (charLen == 0) return ""
            require(charLen > 0 && pos + charLen * 2 <= data.size) {
                "Некорректная длина строки: $charLen"
            }
            val str = String(data, pos, charLen * 2, StandardCharsets.UTF_16LE)
            pos += charLen * 2
            return str
        }
    }

    companion object {
        private const val MAGIC_HEADER = "MyTestX"
        private const val HEADER_MAGIC_BYTES = 14

        private const val TASK_TYPE_SINGLE = 1
        private const val TASK_TYPE_MULTIPLE = 2
        private const val TASK_TYPE_ORDER = 3
        private const val TASK_TYPE_COLLATION = 4
        private const val TASK_TYPE_TRUE_FALSE = 5
        private const val TASK_TYPE_ENTER_NUM = 6
        private const val TASK_TYPE_ENTER_TEXT = 7
        private const val TASK_TYPE_IMAGE_POINT = 8
        private const val TASK_TYPE_WORD = 9

        private val CP1251: Charset = Charset.forName("windows-1251")
        private val SKIP_GROUP_REGEX = Regex("^\\{\\\\(?:\\*\\\\|fonttbl|colortbl|stylesheet|info|pict|object)\\b")
        private val CONTROL_WORD_REGEX = Regex("^([a-zA-Z]+)(-?\\d+)? ?")
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

        /**
         * Проверяет сигнатуру `.mtf` по расшифровке первых 14 байт без распаковки всего файла.
         */
        fun isMtfSignature(raw: ByteArray): Boolean {
            if (raw.size < HEADER_MAGIC_BYTES) return false
            val headDecrypted = MtfCrypto.decrypt(raw, maxBytes = HEADER_MAGIC_BYTES)
            return String(headDecrypted, 0, HEADER_MAGIC_BYTES, StandardCharsets.UTF_16LE) == MAGIC_HEADER
        }

        /**
         * Преобразует RTF/HTML-строку из базы MyTestX в чистый UTF-8 текст.
         */
        fun cleanText(input: String): String {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.startsWith("{\\rtf", ignoreCase = true)) {
                return rtfToPlainText(input)
            }
            if (trimmed.contains('<') && trimmed.contains('>') &&
                (trimmed.contains("<p", ignoreCase = true) ||
                    trimmed.contains("<br", ignoreCase = true) ||
                    trimmed.contains("<html", ignoreCase = true) ||
                    trimmed.contains("<span", ignoreCase = true))
            ) {
                return trimmed
                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
                    .replace(HTML_TAG_REGEX, "")
                    .replace("&nbsp;", " ")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&amp;", "&")
                    .replace("&quot;", "\"")
                    .replace(MULTI_NEWLINE_REGEX, "\n\n")
                    .trim()
            }
            return trimmed
        }

        private fun rtfToPlainText(rtf: String): String {
            val out = StringBuilder(rtf.length)
            val pendingCp1251 = ByteArrayOutputStream()
            var depth = 0
            var skipDepth = -1

            fun flushPendingBytes() {
                if (pendingCp1251.size() > 0) {
                    out.append(String(pendingCp1251.toByteArray(), CP1251))
                    pendingCp1251.reset()
                }
            }

            var i = 0
            while (i < rtf.length) {
                val ch = rtf[i]
                when (ch) {
                    '{' -> {
                        flushPendingBytes()
                        depth++
                        if (skipDepth == -1) {
                            val slice = rtf.substring(i, minOf(rtf.length, i + 24))
                            if (SKIP_GROUP_REGEX.containsMatchIn(slice)) {
                                skipDepth = depth
                            }
                        }
                        i++
                    }
                    '}' -> {
                        flushPendingBytes()
                        if (depth == skipDepth) skipDepth = -1
                        depth--
                        i++
                    }
                    '\r', '\n' -> i++
                    '\\' -> {
                        if (skipDepth != -1) {
                            i++
                            continue
                        }
                        if (i + 1 >= rtf.length) {
                            i++
                            continue
                        }
                        val next = rtf[i + 1]
                        if (next == '\'' && i + 3 < rtf.length) {
                            val hex = rtf.substring(i + 2, i + 4).toIntOrNull(16)
                            if (hex != null) {
                                pendingCp1251.write(hex)
                                i += 4
                                continue
                            }
                        }
                        flushPendingBytes()
                        when (next) {
                            '\\', '{', '}' -> {
                                out.append(next)
                                i += 2
                            }
                            '~' -> {
                                out.append(' ')
                                i += 2
                            }
                            '_' -> {
                                out.append('-')
                                i += 2
                            }
                            '*' -> i += 2
                            else -> {
                                val match = CONTROL_WORD_REGEX.find(rtf.substring(i + 1))
                                if (match != null) {
                                    val word = match.groupValues[1]
                                    val param = match.groupValues[2].toIntOrNull()
                                    i += 1 + match.value.length
                                    when (word) {
                                        "par", "line" -> out.append('\n')
                                        "tab" -> out.append('\t')
                                        "u" -> if (param != null) {
                                            val code = if (param < 0) param + 65536 else param
                                            out.append(code.toChar())
                                            if (i < rtf.length && rtf[i] == '?') {
                                                i++
                                            }
                                        }
                                    }
                                } else {
                                    i += 2
                                }
                            }
                        }
                    }
                    else -> {
                        if (skipDepth == -1) {
                            flushPendingBytes()
                            out.append(ch)
                        }
                        i++
                    }
                }
            }
            flushPendingBytes()
            return out.toString()
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()
        }
    }
}

/**
 * Реализация поточного шифра контейнера `.mtf` (MyTestX 10.x).
 */
internal object MtfCrypto {
    private const val START_KEY = 123456789
    private const val MAGIC_CONST = 777
    private const val C1 = (START_KEY / MAGIC_CONST) and 0xFFFF
    private const val C2 = (START_KEY xor MAGIC_CONST) and 0xFFFF
    private const val INITIAL_KEY = START_KEY and MAGIC_CONST

    fun decrypt(raw: ByteArray, maxBytes: Int = raw.size): ByteArray {
        val len = minOf(raw.size, maxBytes)
        val out = ByteArray(len)
        var key = INITIAL_KEY
        for (i in 0 until len) {
            val keyLo = key and 0xFF
            val plain = (raw[i].toInt() and 0xFF) xor keyLo
            out[i] = plain.toByte()
            val t = (plain + keyLo) and 0xFF
            key = (t * C1 + C2) and 0xFFFF
        }
        return out
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val out = ByteArray(plain.size)
        var key = INITIAL_KEY
        for (i in plain.indices) {
            val keyLo = key and 0xFF
            val plainByte = plain[i].toInt() and 0xFF
            out[i] = (plainByte xor keyLo).toByte()
            val t = (plainByte + keyLo) and 0xFF
            key = (t * C1 + C2) and 0xFFFF
        }
        return out
    }
}
