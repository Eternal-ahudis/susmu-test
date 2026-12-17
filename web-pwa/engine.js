(function (root) {
    "use strict";

    // ===================== RussianSnowballStemmer =====================

    const VOWELS = "аеиоуыэюя";
    const NON_WORD_REGEX = /[^\p{L}\p{N}\s-]+/gu;
    const WHITESPACE_REGEX = /\s+/g;

    const PERFECTIVE_GERUND_GROUP_1 = ["вшись", "вши", "в"];
    const PERFECTIVE_GERUND_GROUP_2 = ["ившись", "ывшись", "ивши", "ывши", "ив", "ыв"];
    const REFLEXIVE = ["ся", "сь"];
    const ADJECTIVE = [
        "ими", "ыми", "его", "ого", "ему", "ому",
        "ее", "ие", "ые", "ое", "ей", "ий", "ый", "ой",
        "ем", "им", "ым", "ом", "их", "ых", "ую", "юю",
        "ая", "яя", "ою", "ею"
    ];
    const PARTICIPLE_GROUP_1 = ["ем", "нн", "вш", "ющ", "щ"];
    const PARTICIPLE_GROUP_2 = ["ивш", "ывш", "ующ"];
    const VERB_GROUP_1 = [
        "ете", "йте", "ешь", "нно",
        "ла", "на", "ли", "ем", "ло", "но", "ет", "ют", "ны", "ть",
        "й", "л", "н"
    ];
    const VERB_GROUP_2 = [
        "ейте", "уйте", "ила", "ыла", "ена", "ите", "или", "ыли",
        "ило", "ыло", "ено", "ует", "уют", "ены", "ить", "ыть", "ишь",
        "ей", "уй", "ил", "ыл", "им", "ым", "ен", "ят", "ит", "ыт", "ую",
        "ю"
    ];
    const NOUN = [
        "иями", "ями", "ами", "иям", "ием", "иях",
        "еи", "ии", "ией", "ей", "ой", "ий", "ям", "ем", "ам", "ом",
        "ах", "ях", "ию", "ью", "ия", "ья", "ев", "ов", "ие", "ье",
        "а", "е", "и", "й", "о", "у", "ы", "ь", "ю", "я"
    ];
    const DERIVATIONAL = ["ость", "ост"];
    const SUPERLATIVE = ["ейше", "ейш"];

    function isVowel(ch) {
        return VOWELS.indexOf(ch) !== -1;
    }

    function findRvStart(word) {
        for (let i = 0; i < word.length; i++) {
            if (isVowel(word[i])) return i + 1;
        }
        return word.length;
    }

    function findRegionStart(word, fromIndex) {
        let seenVowel = false;
        for (let i = fromIndex; i < word.length; i++) {
            if (isVowel(word[i])) {
                seenVowel = true;
            } else if (seenVowel) {
                return i + 1;
            }
        }
        return word.length;
    }

    function removeSuffixInRegion(word, regionStart, suffixes) {
        for (let i = 0; i < suffixes.length; i++) {
            const suffix = suffixes[i];
            const cutIndex = word.length - suffix.length;
            if (cutIndex >= regionStart && word.endsWith(suffix)) {
                return word.slice(0, cutIndex);
            }
        }
        return null;
    }

    function removeGroup1Suffix(word, regionStart, suffixes) {
        for (let i = 0; i < suffixes.length; i++) {
            const suffix = suffixes[i];
            const cutIndex = word.length - suffix.length;
            if (cutIndex >= regionStart && word.endsWith(suffix)) {
                if (cutIndex > 0 && (word[cutIndex - 1] === "а" || word[cutIndex - 1] === "я")) {
                    return word.slice(0, cutIndex);
                }
            }
        }
        return null;
    }

    function removePerfectiveGerund(word, rvStart) {
        const g2 = removeSuffixInRegion(word, rvStart, PERFECTIVE_GERUND_GROUP_2);
        if (g2 !== null) return g2;
        return removeGroup1Suffix(word, rvStart, PERFECTIVE_GERUND_GROUP_1);
    }

    function removeAdjectival(word, rvStart) {
        const withoutAdj = removeSuffixInRegion(word, rvStart, ADJECTIVE);
        if (withoutAdj === null) return null;
        const p2 = removeSuffixInRegion(withoutAdj, rvStart, PARTICIPLE_GROUP_2);
        if (p2 !== null) return p2;
        const p1 = removeGroup1Suffix(withoutAdj, rvStart, PARTICIPLE_GROUP_1);
        if (p1 !== null) return p1;
        return withoutAdj;
    }

    function removeVerb(word, rvStart) {
        const v2 = removeSuffixInRegion(word, rvStart, VERB_GROUP_2);
        if (v2 !== null) return v2;
        return removeGroup1Suffix(word, rvStart, VERB_GROUP_1);
    }

    function undoubleN(word, rvStart) {
        if (word.length - 2 >= rvStart && word.endsWith("нн")) {
            return word.slice(0, -1);
        }
        return null;
    }

    class RussianSnowballStemmer {
        stem(word) {
            const normalized = String(word || "").toLowerCase().replace(/ё/g, "е").trim();
            if (normalized.length < 2) return normalized;

            const rvStart = findRvStart(normalized);
            if (rvStart >= normalized.length) return normalized;

            const r1Start = findRegionStart(normalized, 0);
            const r2Start = findRegionStart(normalized, r1Start);

            let current = normalized;

            const afterGerund = removePerfectiveGerund(current, rvStart);
            if (afterGerund !== null) {
                current = afterGerund;
            } else {
                current = removeSuffixInRegion(current, rvStart, REFLEXIVE) || current;
                const afterAdj = removeAdjectival(current, rvStart);
                if (afterAdj !== null) {
                    current = afterAdj;
                } else {
                    const afterVerb = removeVerb(current, rvStart);
                    if (afterVerb !== null) {
                        current = afterVerb;
                    } else {
                        const afterNoun = removeSuffixInRegion(current, rvStart, NOUN);
                        if (afterNoun !== null) {
                            current = afterNoun;
                        }
                    }
                }
            }

            if (current.length > rvStart && current.endsWith("и")) {
                current = current.slice(0, -1);
            }

            if (current.length > r2Start) {
                const afterDerivational = removeSuffixInRegion(current, r2Start, DERIVATIONAL);
                if (afterDerivational !== null) {
                    current = afterDerivational;
                }
            }

            if (current.length > rvStart) {
                const afterUndouble = undoubleN(current, rvStart);
                if (afterUndouble !== null) {
                    current = afterUndouble;
                } else {
                    const afterSuper = removeSuffixInRegion(current, rvStart, SUPERLATIVE);
                    if (afterSuper !== null) {
                        current = undoubleN(afterSuper, rvStart) || afterSuper;
                    } else if (current.endsWith("ь") && current.length - 1 >= rvStart) {
                        current = current.slice(0, -1);
                    }
                }
            }

            return current;
        }

        stemPhrase(phrase) {
            const cleaned = String(phrase || "")
                .toLowerCase()
                .replace(/ё/g, "е")
                .replace(NON_WORD_REGEX, " ")
                .trim();
            if (!cleaned) return "";

            return cleaned
                .split(WHITESPACE_REGEX)
                .filter((w) => w.length > 0)
                .map((w) => this.stem(w))
                .join(" ");
        }
    }

    // ===================== TextAnswerMatcher =====================

    const OUTER_PUNCTUATION_REGEX = /^[\p{P}«»„“”]+|[\p{P}«»„“”]+$/gu;
    const CYRILLIC_RANGE_REGEX = /[а-я]/;
    const LATIN_RANGE_REGEX = /[a-z]/;

    const LATIN_TO_CYRILLIC = {
        a: "а", b: "в", c: "с", e: "е", h: "н", k: "к",
        m: "м", o: "о", p: "р", t: "т", x: "х", y: "у"
    };

    const CYRILLIC_TO_LATIN = {
        "а": "a", "в": "b", "с": "c", "е": "e", "н": "h", "к": "k",
        "м": "m", "о": "o", "р": "p", "т": "t", "х": "x", "у": "y"
    };

    const MEDICAL_SYNONYM_GROUPS = [
        ["ад", "артериальное давление"],
        ["чсс", "частота сердечных сокращений", "пульс"],
        ["чдд", "частота дыхательных движений"],
        ["экг", "электрокардиограмма", "электрокардиография"],
        ["узи", "ультразвуковое исследование"],
        ["мрт", "магнитно-резонансная томография"],
        ["кт", "компьютерная томография"],
        ["цнс", "центральная нервная система"],
        ["пнс", "периферическая нервная система"],
        ["жкт", "желудочно-кишечный тракт", "желудочно кишечный тракт"],
        ["ссс", "сердечно-сосудистая система", "сердечно сосудистая система"],
        ["оак", "общий анализ крови"],
        ["оам", "общий анализ мочи"],
        ["соэ", "скорость оседания эритроцитов"],
        ["днк", "дезоксирибонуклеиновая кислота"],
        ["рнк", "рибонуклеиновая кислота"],
        ["атф", "аденозинтрифосфат", "аденозинтрифосфорная кислота"],
        ["ибс", "ишемическая болезнь сердца"],
        ["хсн", "хроническая сердечная недостаточность"],
        ["гб", "гипертоническая болезнь"],
        ["сд", "сахарный диабет"],
        ["им", "инфаркт миокарда"],
        ["онмк", "острое нарушение мозгового кровообращения"],
        ["ивл", "искусственная вентиляция легких"],
        ["хобл", "хроническая обструктивная болезнь легких"],
        ["гэрб", "гастроэзофагеальная рефлюксная болезнь"],
        ["орви", "острая респираторная вирусная инфекция"],
        ["вич", "вирус иммунодефицита человека"],
        ["в/в", "внутривенно"],
        ["в/м", "внутримышечно"],
        ["п/к", "подкожно"]
    ];

    function replaceLookalikes(text, mapping) {
        let out = "";
        for (let i = 0; i < text.length; i++) {
            const ch = text[i];
            out += Object.prototype.hasOwnProperty.call(mapping, ch) ? mapping[ch] : ch;
        }
        return out;
    }

    class TextAnswerMatcher {
        constructor(stemmer) {
            this.stemmer = stemmer || new RussianSnowballStemmer();
        }

        normalizeBase(text) {
            return String(text || "")
                .trim()
                .toLowerCase()
                .replace(/ё/g, "е")
                .replace(OUTER_PUNCTUATION_REGEX, "")
                .replace(WHITESPACE_REGEX, " ")
                .trim();
        }

        normalizeForReference(studentInput, reference) {
            const baseInput = this.normalizeBase(studentInput);
            const baseRef = this.normalizeBase(reference);
            const refHasCyrillic = CYRILLIC_RANGE_REGEX.test(baseRef);
            const refHasLatin = LATIN_RANGE_REGEX.test(baseRef);

            if (refHasCyrillic && !refHasLatin) {
                return replaceLookalikes(baseInput, LATIN_TO_CYRILLIC);
            }
            if (refHasLatin && !refHasCyrillic) {
                return replaceLookalikes(baseInput, CYRILLIC_TO_LATIN);
            }
            return baseInput;
        }

        maxTyposAllowed(referenceLength) {
            if (referenceLength <= 4) return 0;
            if (referenceLength <= 8) return 1;
            return 2;
        }

        damerauLevenshteinDistance(source, target) {
            if (source === target) return 0;
            if (!source.length) return target.length;
            if (!target.length) return source.length;

            const m = source.length;
            const n = target.length;
            const dp = Array.from({ length: m + 1 }, () => new Array(n + 1).fill(0));

            for (let i = 0; i <= m; i++) dp[i][0] = i;
            for (let j = 0; j <= n; j++) dp[0][j] = j;

            for (let i = 1; i <= m; i++) {
                for (let j = 1; j <= n; j++) {
                    const cost = source[i - 1] === target[j - 1] ? 0 : 1;
                    let best = Math.min(
                        dp[i - 1][j] + 1,
                        dp[i][j - 1] + 1,
                        dp[i - 1][j - 1] + cost
                    );
                    if (
                        i > 1 && j > 1 &&
                        source[i - 1] === target[j - 2] &&
                        source[i - 2] === target[j - 1]
                    ) {
                        best = Math.min(best, dp[i - 2][j - 2] + 1);
                    }
                    dp[i][j] = best;
                }
            }
            return dp[m][n];
        }

        matchesMedicalDictionary(normInput, normRef) {
            const inputStem = this.stemmer.stemPhrase(normInput);
            const refStem = this.stemmer.stemPhrase(normRef);

            return MEDICAL_SYNONYM_GROUPS.some((group) => {
                const inputInGroup = group.some((term) => {
                    const normTerm = this.normalizeBase(term);
                    return normTerm === normInput ||
                        (Boolean(inputStem) && this.stemmer.stemPhrase(normTerm) === inputStem);
                });
                const refInGroup = group.some((term) => {
                    const normTerm = this.normalizeBase(term);
                    return normTerm === normRef ||
                        (Boolean(refStem) && this.stemmer.stemPhrase(normTerm) === refStem);
                });
                return inputInGroup && refInGroup;
            });
        }

        match(studentInput, correctAnswers, autoSynonyms, allowTypos) {
            const refs = (correctAnswers || []).filter((s) => String(s || "").trim().length > 0);
            const synonyms = (autoSynonyms || []).filter((s) => String(s || "").trim().length > 0);
            const typosEnabled = allowTypos !== false;

            if (!String(studentInput || "").trim() || refs.length === 0) {
                return {
                    isMatch: false,
                    matchType: "NO_MATCH",
                    needsManualReview: false,
                    matchedReference: null,
                    editDistance: 0
                };
            }

            // 1. Точное совпадение
            for (const reference of refs) {
                const normInput = this.normalizeForReference(studentInput, reference);
                const normRef = this.normalizeBase(reference);
                if (normInput === normRef) {
                    return {
                        isMatch: true,
                        matchType: "EXACT",
                        needsManualReview: false,
                        matchedReference: reference,
                        editDistance: 0
                    };
                }
            }

            // 2. Стемминг Snowball
            for (const reference of refs) {
                const normInput = this.normalizeForReference(studentInput, reference);
                const normRef = this.normalizeBase(reference);
                const refStem = this.stemmer.stemPhrase(normRef);
                if (refStem && this.stemmer.stemPhrase(normInput) === refStem) {
                    return {
                        isMatch: true,
                        matchType: "STEMMED",
                        needsManualReview: false,
                        matchedReference: reference,
                        editDistance: 0
                    };
                }
            }

            // 3а. Медицинский словарь сокращений
            for (const reference of refs) {
                const normInput = this.normalizeForReference(studentInput, reference);
                const normRef = this.normalizeBase(reference);
                if (this.matchesMedicalDictionary(normInput, normRef)) {
                    return {
                        isMatch: true,
                        matchType: "MEDICAL_SYNONYM",
                        needsManualReview: false,
                        matchedReference: reference,
                        editDistance: 0
                    };
                }
            }

            // 3б. Авто-синонимы
            for (const synonym of synonyms) {
                const normInput = this.normalizeForReference(studentInput, synonym);
                const normSyn = this.normalizeBase(synonym);
                const synStem = this.stemmer.stemPhrase(normSyn);
                if (normInput === normSyn || (synStem && this.stemmer.stemPhrase(normInput) === synStem)) {
                    return {
                        isMatch: true,
                        matchType: "AUTO_SYNONYM",
                        needsManualReview: true,
                        matchedReference: synonym,
                        editDistance: 0
                    };
                }
            }

            // 4. Дамерау-Левенштейн
            let bestRejectedDistance = Number.MAX_SAFE_INTEGER;
            let bestRejectedRef = null;
            let bestRejectedMaxAllowed = 0;

            for (const reference of refs) {
                const normInput = this.normalizeForReference(studentInput, reference);
                const normRef = this.normalizeBase(reference);
                const maxAllowed = this.maxTyposAllowed(normRef.length);
                const distance = this.damerauLevenshteinDistance(normInput, normRef);

                if (typosEnabled && maxAllowed > 0 && distance <= maxAllowed) {
                    return {
                        isMatch: true,
                        matchType: "TYPO_TOLERANT",
                        needsManualReview: distance === maxAllowed,
                        matchedReference: reference,
                        editDistance: distance
                    };
                }

                if (distance < bestRejectedDistance) {
                    bestRejectedDistance = distance;
                    bestRejectedRef = reference;
                    bestRejectedMaxAllowed = maxAllowed;
                }
            }

            const borderlineRejected = bestRejectedRef !== null &&
                this.normalizeBase(bestRejectedRef).length >= 5 &&
                bestRejectedDistance === bestRejectedMaxAllowed + 1;

            return {
                isMatch: false,
                matchType: "NO_MATCH",
                needsManualReview: borderlineRejected,
                matchedReference: bestRejectedRef,
                editDistance: bestRejectedDistance === Number.MAX_SAFE_INTEGER ? 0 : bestRejectedDistance
            };
        }
    }

    // ===================== NumberAnswerMatcher =====================

    const EPSILON = 1e-9;

    class NumberAnswerMatcher {
        parseNumber(rawInput) {
            const normalized = String(rawInput || "")
                .trim()
                .replace(/\u00A0/g, "")
                .replace(/\s+/g, "")
                .replace(/,/g, ".")
                .replace(/−/g, "-");
            if (!normalized) return null;
            const value = Number(normalized);
            return Number.isFinite(value) ? value : null;
        }

        match(studentInput, expectedRange) {
            if (!expectedRange) {
                return { isMatch: false, parsedValue: null };
            }
            const parsed = this.parseNumber(studentInput);
            if (parsed === null) {
                return { isMatch: false, parsedValue: null };
            }
            const min = expectedRange.min !== undefined ? expectedRange.min : null;
            const max = expectedRange.max !== undefined ? expectedRange.max : null;
            if (min === null && max === null) {
                return { isMatch: false, parsedValue: parsed };
            }
            let matches = false;
            if (min !== null && max !== null && Math.abs(min - max) <= EPSILON) {
                matches = Math.abs(parsed - min) <= EPSILON;
            } else {
                const meetsMin = min === null || parsed >= min - EPSILON;
                const meetsMax = max === null || parsed <= max + EPSILON;
                matches = meetsMin && meetsMax;
            }
            return { isMatch: matches, parsedValue: parsed };
        }
    }

    // ===================== AnswerChecker & TestGrader =====================

    class AnswerChecker {
        constructor(textMatcher, numberMatcher) {
            this.textMatcher = textMatcher || new TextAnswerMatcher();
            this.numberMatcher = numberMatcher || new NumberAnswerMatcher();
        }

        check(question, answer, allowTypos) {
            const maxPoints = Math.max(1, Number(question.points) || 1);
            if (!answer) {
                return {
                    questionId: question.id,
                    isCorrect: false,
                    earnedPoints: 0,
                    maxPoints,
                    needsManualReview: false,
                    matchReason: "Ответ не дан",
                    matchedReference: null,
                    questionText: question.text,
                    studentAnswer: null
                };
            }

            switch (question.type) {
                case "SINGLE_CHOICE": {
                    const correctIds = (question.options || []).filter((o) => o.isCorrect).map((o) => o.id);
                    const sel = answer.selectedOptionIds || [];
                    const correct = correctIds.length === 1 && sel.length === 1 && sel[0] === correctIds[0];
                    return {
                        questionId: question.id,
                        isCorrect: correct,
                        earnedPoints: correct ? maxPoints : 0,
                        maxPoints,
                        needsManualReview: false,
                        matchReason: correct ? "SINGLE_CHOICE" : "NO_MATCH",
                        questionText: question.text
                    };
                }
                case "MULTIPLE_CHOICE": {
                    const correctSet = new Set((question.options || []).filter((o) => o.isCorrect).map((o) => o.id));
                    const selSet = new Set(answer.selectedOptionIds || []);
                    const correct = correctSet.size > 0 &&
                        correctSet.size === selSet.size &&
                        Array.from(correctSet).every((id) => selSet.has(id));
                    return {
                        questionId: question.id,
                        isCorrect: correct,
                        earnedPoints: correct ? maxPoints : 0,
                        maxPoints,
                        needsManualReview: false,
                        matchReason: correct ? "MULTIPLE_CHOICE" : "NO_MATCH",
                        questionText: question.text
                    };
                }
                case "TEXT_INPUT": {
                    const res = this.textMatcher.match(
                        answer.textAnswer || "",
                        question.correctTextAnswers || [],
                        question.autoSynonyms || [],
                        allowTypos !== false
                    );
                    return {
                        questionId: question.id,
                        isCorrect: res.isMatch,
                        earnedPoints: res.isMatch ? maxPoints : 0,
                        maxPoints,
                        needsManualReview: res.needsManualReview,
                        matchReason: res.matchType,
                        matchedReference: res.matchedReference || (question.correctTextAnswers || [])[0] || null,
                        questionText: question.text,
                        studentAnswer: answer.textAnswer || ""
                    };
                }
                case "NUMBER_INPUT": {
                    const res = this.numberMatcher.match(answer.textAnswer || "", question.numberRange || null);
                    return {
                        questionId: question.id,
                        isCorrect: res.isMatch,
                        earnedPoints: res.isMatch ? maxPoints : 0,
                        maxPoints,
                        needsManualReview: false,
                        matchReason: res.isMatch ? "NUMBER_RANGE" : "NO_MATCH",
                        questionText: question.text,
                        studentAnswer: answer.textAnswer || ""
                    };
                }
                case "ORDERING": {
                    const expectedOrder = (question.options || []).map((o) => o.id);
                    const actualOrder = answer.orderedOptionIds || [];
                    const correct = expectedOrder.length > 0 &&
                        expectedOrder.length === actualOrder.length &&
                        expectedOrder.every((id, i) => actualOrder[i] === id);
                    return {
                        questionId: question.id,
                        isCorrect: correct,
                        earnedPoints: correct ? maxPoints : 0,
                        maxPoints,
                        needsManualReview: false,
                        matchReason: correct ? "ORDERING" : "NO_MATCH",
                        questionText: question.text
                    };
                }
                case "MATCHING": {
                    const pairs = question.matchingPairs || [];
                    const matched = answer.matchedPairs || {};
                    const correct = pairs.length > 0 && pairs.every((p) => matched[p.id] === p.id);
                    return {
                        questionId: question.id,
                        isCorrect: correct,
                        earnedPoints: correct ? maxPoints : 0,
                        maxPoints,
                        needsManualReview: false,
                        matchReason: correct ? "MATCHING" : "NO_MATCH",
                        questionText: question.text
                    };
                }
                default:
                    return {
                        questionId: question.id,
                        isCorrect: false,
                        earnedPoints: 0,
                        maxPoints,
                        needsManualReview: false,
                        matchReason: "NO_MATCH",
                        questionText: question.text
                    };
            }
        }
    }

    class TestGrader {
        constructor(answerChecker) {
            this.answerChecker = answerChecker || new AnswerChecker();
        }

        gradeForScale(percentage, scale) {
            const g = scale || { grade5MinPercent: 85, grade4MinPercent: 70, grade3MinPercent: 55 };
            if (percentage >= (g.grade5MinPercent ?? 85)) return 5;
            if (percentage >= (g.grade4MinPercent ?? 70)) return 4;
            if (percentage >= (g.grade3MinPercent ?? 55)) return 3;
            return 2;
        }

        grade(test, answersMap, questionsToGrade) {
            const questions = questionsToGrade || test.questions || [];
            const allowTypos = test.settings ? test.settings.allowTypos !== false : true;
            const results = questions.map((q) => this.answerChecker.check(q, answersMap[q.id], allowTypos));
            const maxPoints = results.reduce((sum, r) => sum + r.maxPoints, 0);
            const earnedPoints = results.reduce((sum, r) => sum + r.earnedPoints, 0);
            const percentage = maxPoints === 0 ? 0 : Math.round((earnedPoints / maxPoints) * 1000) / 10;
            const grade = this.gradeForScale(percentage, test.settings ? test.settings.gradeScale : null);
            return {
                earnedPoints,
                maxPoints,
                percentage,
                grade,
                passed: grade >= 3,
                questionResults: results
            };
        }
    }

    const api = {
        RussianSnowballStemmer,
        TextAnswerMatcher,
        NumberAnswerMatcher,
        AnswerChecker,
        TestGrader
    };

    if (typeof module !== "undefined" && module.exports) {
        module.exports = api;
    } else {
        root.SusmuEngine = api;
    }
})(typeof window !== "undefined" ? window : globalThis);
