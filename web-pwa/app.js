(function () {
    "use strict";

    const engine = window.SusmuEngine;
    const storage = window.SusmuPwaStorage;

    const stemmer = new engine.RussianSnowballStemmer();
    const textMatcher = new engine.TextAnswerMatcher(stemmer);
    const numberMatcher = new engine.NumberAnswerMatcher();
    const answerChecker = new engine.AnswerChecker(textMatcher, numberMatcher);
    const grader = new engine.TestGrader(answerChecker);

    const state = {
        activeTab: "tests",
        savedTests: [],
        attempts: [],
        pendingDeleteId: null,
        activeRecord: null,
        runQuestions: [],
        answers: {},
        checkedMap: {},
        freeWarning: null,
        emptyCheckCount: 0,
        currentIndex: 0,
        remainingSeconds: null,
        timerHandle: null,
        lastReviewEntries: [],
        reviewFilter: "all"
    };

    const els = {
        headerTitle: document.getElementById("headerTitle"),
        viewHome: document.getElementById("viewHome"),
        viewRunner: document.getElementById("viewRunner"),
        viewResult: document.getElementById("viewResult"),
        tabTests: document.getElementById("tabTests"),
        tabHistory: document.getElementById("tabHistory"),
        paneTests: document.getElementById("paneTests"),
        paneHistory: document.getElementById("paneHistory"),
        fileInput: document.getElementById("fileInput"),
        btnOpenFile: document.getElementById("btnOpenFile"),
        importError: document.getElementById("importError"),
        testsList: document.getElementById("testsList"),
        historyList: document.getElementById("historyList"),
        runnerTestTitle: document.getElementById("runnerTestTitle"),
        runnerProgressLabel: document.getElementById("runnerProgressLabel"),
        runnerTimer: document.getElementById("runnerTimer"),
        runnerProgressBar: document.getElementById("runnerProgressBar"),
        questionDots: document.getElementById("questionDots"),
        questionNumLabel: document.getElementById("questionNumLabel"),
        questionPointsLabel: document.getElementById("questionPointsLabel"),
        questionText: document.getElementById("questionText"),
        questionMediaWrap: document.getElementById("questionMediaWrap"),
        questionMediaImg: document.getElementById("questionMediaImg"),
        btnZoomImage: document.getElementById("btnZoomImage"),
        questionAnswerArea: document.getElementById("questionAnswerArea"),
        freeFeedbackBox: document.getElementById("freeFeedbackBox"),
        freeFeedbackTitle: document.getElementById("freeFeedbackTitle"),
        freeFeedbackCorrect: document.getElementById("freeFeedbackCorrect"),
        freeFeedbackExplanation: document.getElementById("freeFeedbackExplanation"),
        btnPrev: document.getElementById("btnPrev"),
        btnCheckFree: document.getElementById("btnCheckFree"),
        btnNext: document.getElementById("btnNext"),
        btnExitRunner: document.getElementById("btnExitRunner"),
        resultStatusBadge: document.getElementById("resultStatusBadge"),
        resultManualBadge: document.getElementById("resultManualBadge"),
        resultGradeBox: document.getElementById("resultGradeBox"),
        resultScoreLine: document.getElementById("resultScoreLine"),
        resultPercentLine: document.getElementById("resultPercentLine"),
        btnBackToLibrary: document.getElementById("btnBackToLibrary"),
        btnRetryTest: document.getElementById("btnRetryTest"),
        btnFilterAll: document.getElementById("btnFilterAll"),
        btnFilterErrors: document.getElementById("btnFilterErrors"),
        resultReviewList: document.getElementById("resultReviewList"),
        deleteModal: document.getElementById("deleteModal"),
        deleteModalText: document.getElementById("deleteModalText"),
        btnDeleteCancel: document.getElementById("btnDeleteCancel"),
        btnDeleteConfirm: document.getElementById("btnDeleteConfirm"),
        warningModal: document.getElementById("warningModal"),
        warningModalText: document.getElementById("warningModalText"),
        btnWarningOk: document.getElementById("btnWarningOk"),
        imageModal: document.getElementById("imageModal"),
        modalZoomImg: document.getElementById("modalZoomImg"),
        btnCloseImageModal: document.getElementById("btnCloseImageModal")
    };

    function showView(name) {
        els.viewHome.classList.add("hidden");
        els.viewRunner.classList.add("hidden");
        els.viewResult.classList.add("hidden");
        if (name === "home") els.viewHome.classList.remove("hidden");
        if (name === "runner") els.viewRunner.classList.remove("hidden");
        if (name === "result") els.viewResult.classList.remove("hidden");
    }

    function setTab(tab) {
        state.activeTab = tab;
        els.tabTests.classList.toggle("is-active", tab === "tests");
        els.tabHistory.classList.toggle("is-active", tab === "history");
        els.tabTests.setAttribute("aria-selected", String(tab === "tests"));
        els.tabHistory.setAttribute("aria-selected", String(tab === "history"));
        els.paneTests.classList.toggle("hidden", tab !== "tests");
        els.paneHistory.classList.toggle("hidden", tab !== "history");
    }

    function showImportError(msg) {
        if (!msg) {
            els.importError.classList.add("hidden");
            els.importError.textContent = "";
        } else {
            els.importError.textContent = msg;
            els.importError.classList.remove("hidden");
        }
    }

    function pluralQuestions(count) {
        const n = Math.abs(count) % 100;
        const n1 = n % 10;
        if (n > 10 && n < 20) return count + " вопросов";
        if (n1 > 1 && n1 < 5) return count + " вопроса";
        if (n1 === 1) return count + " вопрос";
        return count + " вопросов";
    }

    function pluralPoints(points) {
        const n = Math.abs(points) % 100;
        const n1 = n % 10;
        if (n > 10 && n < 20) return points + " баллов";
        if (n1 > 1 && n1 < 5) return points + " балла";
        if (n1 === 1) return points + " балл";
        return points + " баллов";
    }

    function formatClock(totalSeconds) {
        const s = Math.max(0, Math.floor(totalSeconds));
        const m = Math.floor(s / 60);
        const sec = s % 60;
        return String(m).padStart(2, "0") + ":" + String(sec).padStart(2, "0");
    }

    function formatDate(ts) {
        try {
            return new Date(ts).toLocaleString("ru-RU", {
                day: "2-digit",
                month: "2-digit",
                hour: "2-digit",
                minute: "2-digit"
            });
        } catch (e) {
            return "";
        }
    }

    function shuffleArray(arr) {
        const copy = arr.slice();
        for (let i = copy.length - 1; i > 0; i--) {
            const j = Math.floor(Math.random() * (i + 1));
            const tmp = copy[i];
            copy[i] = copy[j];
            copy[j] = tmp;
        }
        return copy;
    }

    function guessImageMime(fileName) {
        const ext = String(fileName || "").split(".").pop().toLowerCase();
        if (ext === "png") return "image/png";
        if (ext === "webp") return "image/webp";
        if (ext === "gif") return "image/gif";
        if (ext === "svg") return "image/svg+xml";
        return "image/jpeg";
    }

    function uint8ToBase64(bytes) {
        let binary = "";
        const chunkSize = 0x8000;
        for (let i = 0; i < bytes.length; i += chunkSize) {
            binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
        }
        return btoa(binary);
    }

    function createSimpleId(prefix) {
        return prefix + "_" + Math.random().toString(36).slice(2, 10) + "_" + Date.now().toString(36);
    }

    function normalizeImportedTest(parsedData, fileName) {
        if (Array.isArray(parsedData)) {
            const questions = parsedData
                .map((item, idx) => {
                    const text = String(item.question || item.text || "").trim();
                    const optsRaw = Array.isArray(item.options) ? item.options : [];
                    const correctRaw = String(item.answer ?? item.correct ?? "").trim();
                    const options = optsRaw.map((o, oIdx) => {
                        const oText = typeof o === "string" ? o : String(o.text || "");
                        const isCorr = typeof o === "object" && o !== null && "isCorrect" in o
                            ? Boolean(o.isCorrect)
                            : (oText.trim().toLowerCase() === correctRaw.toLowerCase() || String(oIdx) === correctRaw);
                        return {
                            id: (typeof o === "object" && o && o.id) ? String(o.id) : "opt_" + (idx + 1) + "_" + (oIdx + 1),
                            text: oText,
                            isCorrect: isCorr,
                            pinToBottom: Boolean(o && o.pinToBottom)
                        };
                    });
                    if (!text) return null;
                    if (options.length >= 2) {
                        const correctCount = options.filter((o) => o.isCorrect).length;
                        return {
                            id: "q_" + (idx + 1),
                            type: correctCount > 1 ? "MULTIPLE_CHOICE" : "SINGLE_CHOICE",
                            text,
                            rephrasedVariants: [],
                            mediaFileName: null,
                            pool: "BOTH",
                            points: Number(item.points) || 1,
                            options,
                            correctTextAnswers: [],
                            autoSynonyms: [],
                            numberRange: null,
                            matchingPairs: [],
                            explanation: item.explanation || null
                        };
                    }
                    if (correctRaw) {
                        return {
                            id: "q_" + (idx + 1),
                            type: "TEXT_INPUT",
                            text,
                            rephrasedVariants: [],
                            mediaFileName: null,
                            pool: "BOTH",
                            points: Number(item.points) || 1,
                            options: [],
                            correctTextAnswers: [correctRaw],
                            autoSynonyms: [],
                            numberRange: null,
                            matchingPairs: [],
                            explanation: item.explanation || null
                        };
                    }
                    return null;
                })
                .filter(Boolean);

            if (!questions.length) {
                throw new Error("В файле не найдены вопросы подходящего формата");
            }
            return {
                id: createSimpleId("test"),
                title: fileName.replace(/\.(json|mtest|mtf)$/i, "") || "Тест",
                subject: "Самоподготовка",
                description: "",
                settings: {
                    mode: "FREE",
                    timeLimitSeconds: null,
                    questionLimit: null,
                    shuffleQuestions: true,
                    shuffleAnswers: true,
                    allowTypos: true,
                    useRephrasedQuestions: false,
                    gradeScale: { grade5MinPercent: 85, grade4MinPercent: 70, grade3MinPercent: 55 }
                },
                questions
            };
        }

        if (parsedData && typeof parsedData === "object" && Array.isArray(parsedData.questions)) {
            if (!parsedData.questions.length) {
                throw new Error("В выбранном файле нет ни одного вопроса");
            }
            return Object.assign({}, parsedData, {
                id: parsedData.id || createSimpleId("test"),
                title: parsedData.title || fileName.replace(/\.(json|mtest|mtf)$/i, "") || "Тест",
                subject: parsedData.subject || "Самоподготовка"
            });
        }

        throw new Error("Не удалось прочитать структуру выбранного файла");
    }

    function readFileAsArrayBuffer(file) {
        if (typeof file.arrayBuffer === "function") {
            return file.arrayBuffer();
        }
        return new Promise((resolve, reject) => {
            const reader = new FileReader();
            reader.onload = () => resolve(reader.result);
            reader.onerror = () => reject(new Error("Не удалось прочитать файл с устройства"));
            reader.readAsArrayBuffer(file);
        });
    }

    function decodeUtf8(bytes) {
        if (typeof TextDecoder === "function") {
            return new TextDecoder("utf-8").decode(bytes);
        }
        let binary = "";
        const chunkSize = 0x8000;
        for (let i = 0; i < bytes.length; i += chunkSize) {
            binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
        }
        return decodeURIComponent(escape(binary));
    }

    async function importSelectedFile(file) {
        showImportError("");
        const lowerName = String(file.name || "").toLowerCase();
        const buf = await readFileAsArrayBuffer(file);
        const bytes = new Uint8Array(buf);
        const mediaMap = {};
        let testDoc;

        const isZipSig = bytes.length >= 2 && bytes[0] === 0x50 && bytes[1] === 0x4B;
        const mtfParser = window.SusmuMtfParser;
        const isMtfSig = Boolean(mtfParser && mtfParser.isMtfSignature(bytes));

        if (isZipSig || lowerName.endsWith(".mtest") || lowerName.endsWith(".zip")) {
            if (typeof window.JSZip !== "function") {
                throw new Error("Не удалось загрузить распаковщик архива");
            }
            const zip = await window.JSZip.loadAsync(buf);
            const testEntry = zip.file("test.json") || zip.file(/test\.json$/i)[0];
            if (!testEntry) {
                throw new Error("Внутри файла теста отсутствует описание заданий");
            }
            const rawText = await testEntry.async("string");
            testDoc = normalizeImportedTest(JSON.parse(rawText), file.name);

            const entries = Object.keys(zip.files);
            for (let i = 0; i < entries.length; i++) {
                const entryPath = entries[i];
                const entry = zip.files[entryPath];
                if (entry.dir) continue;
                if (entryPath.includes("..") || entryPath.includes("\\")) continue;
                if (entryPath.startsWith("media/")) {
                    const relName = entryPath.slice("media/".length);
                    if (!relName || relName.includes("/")) continue;
                    const mediaBytes = await entry.async("uint8array");
                    const mime = guessImageMime(relName);
                    mediaMap[relName] = "data:" + mime + ";base64," + uint8ToBase64(mediaBytes);
                }
            }
        } else if (isMtfSig || lowerName.endsWith(".mtf")) {
            if (!mtfParser) {
                throw new Error("Модуль чтения тестов не загружен");
            }
            const parsedMtf = await mtfParser.parseMtfBytes(bytes, file.name);
            testDoc = parsedMtf.test;
            Object.assign(mediaMap, parsedMtf.mediaMap || {});
        } else {
            const rawText = decodeUtf8(bytes);
            let parsedObj;
            try {
                parsedObj = JSON.parse(rawText);
            } catch (parseErr) {
                throw new Error("Не удалось распознать файл теста. Выберите файл формата .mtf или .mtest.");
            }
            testDoc = normalizeImportedTest(parsedObj, file.name);
        }

        const record = {
            id: testDoc.id,
            test: testDoc,
            mediaMap,
            sourceFileName: file.name,
            importedAt: Date.now()
        };
        try {
            await storage.saveTest(record);
            await refreshLibraryAndHistory();
        } catch (storageErr) {
            // В приватном режиме iOS Safari или при нехватке места открываем тест в памяти
        }
        startTestRecord(record);
    }

    function isQuestionValid(q) {
        if (!q || !String(q.text || "").trim()) return false;
        switch (q.type) {
            case "SINGLE_CHOICE":
                return (q.options || []).length >= 2 && (q.options || []).filter((o) => o.isCorrect).length === 1;
            case "MULTIPLE_CHOICE":
                return (q.options || []).length >= 2 && (q.options || []).some((o) => o.isCorrect);
            case "TEXT_INPUT":
                return (q.correctTextAnswers || []).some((a) => String(a || "").trim().length > 0);
            case "NUMBER_INPUT":
                return Boolean(q.numberRange && (q.numberRange.min != null || q.numberRange.max != null));
            case "ORDERING":
                return (q.options || []).length >= 2;
            case "MATCHING":
                return (q.matchingPairs || []).length >= 2;
            default:
                return false;
        }
    }

    function buildRunQuestions(testDoc) {
        const settings = testDoc.settings || {};
        const validAll = (testDoc.questions || []).filter(isQuestionValid);
        const practicePool = validAll.filter((q) => !q.pool || q.pool === "BOTH" || q.pool === "PRACTICE_ONLY");
        let selected = practicePool.length > 0 ? practicePool : validAll;

        if (settings.shuffleQuestions) {
            selected = shuffleArray(selected);
        }
        if (settings.questionLimit && settings.questionLimit > 0) {
            selected = selected.slice(0, settings.questionLimit);
        }

        return selected.map((q) => {
            const displayText = (settings.useRephrasedQuestions && Array.isArray(q.rephrasedVariants) && q.rephrasedVariants.length > 0)
                ? q.rephrasedVariants[Math.floor(Math.random() * q.rephrasedVariants.length)]
                : q.text;

            let displayOptions = (q.options || []).slice();
            if ((q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") && settings.shuffleAnswers) {
                const pinned = displayOptions.filter((o) => o.pinToBottom);
                const unpinned = shuffleArray(displayOptions.filter((o) => !o.pinToBottom));
                displayOptions = unpinned.concat(pinned);
            } else if (q.type === "ORDERING") {
                displayOptions = shuffleArray(displayOptions);
            }

            let matchingRight = [];
            if (q.type === "MATCHING") {
                matchingRight = shuffleArray((q.matchingPairs || []).map((p) => ({ id: p.id, text: p.right })));
            }

            return Object.assign({}, q, {
                displayText,
                displayOptions,
                matchingRight
            });
        });
    }

    function ensureInitialAnswer(q) {
        if (state.answers[q.id]) return state.answers[q.id];
        const initial = {
            questionId: q.id,
            selectedOptionIds: [],
            orderedOptionIds: q.type === "ORDERING" ? q.displayOptions.map((o) => o.id) : [],
            matchedPairs: {},
            textAnswer: ""
        };
        state.answers[q.id] = initial;
        return initial;
    }

    function isQuestionAnswered(q) {
        const ans = state.answers[q.id];
        if (!ans) return false;
        switch (q.type) {
            case "SINGLE_CHOICE":
            case "MULTIPLE_CHOICE":
                return ans.selectedOptionIds.length > 0;
            case "TEXT_INPUT":
            case "NUMBER_INPUT":
                return Boolean(ans.textAnswer && ans.textAnswer.trim().length > 0);
            case "ORDERING":
                return ans.orderedOptionIds.length > 0;
            case "MATCHING":
                return (q.matchingPairs || []).length > 0 &&
                    q.matchingPairs.every((p) => Boolean(ans.matchedPairs[p.id]));
            default:
                return false;
        }
    }

    function startTestRecord(record) {
        const runQuestions = buildRunQuestions(record.test);
        if (!runQuestions.length) {
            showImportError("В этом тесте нет готовых вопросов для тренировки");
            return;
        }

        state.activeRecord = record;
        state.runQuestions = runQuestions;
        state.answers = {};
        state.checkedMap = {};
        state.freeWarning = null;
        state.emptyCheckCount = 0;
        state.currentIndex = 0;

        runQuestions.forEach(ensureInitialAnswer);

        const timeLimit = record.test.settings && record.test.settings.timeLimitSeconds;
        state.remainingSeconds = timeLimit ? Number(timeLimit) : null;

        els.headerTitle.textContent = record.test.subject || record.test.title || "Самоподготовка";
        els.runnerTestTitle.textContent = record.test.title;

        showView("runner");
        startTimer();
        renderCurrentQuestion();
    }

    function startTimer() {
        stopTimer();
        if (state.remainingSeconds == null) {
            els.runnerTimer.classList.add("hidden");
            return;
        }
        els.runnerTimer.classList.remove("hidden");
        updateTimerView();
        state.timerHandle = setInterval(() => {
            if (state.remainingSeconds == null) return;
            state.remainingSeconds = Math.max(0, state.remainingSeconds - 1);
            updateTimerView();
            if (state.remainingSeconds <= 0) {
                stopTimer();
                finishRun();
            }
        }, 1000);
    }

    function stopTimer() {
        if (state.timerHandle) {
            clearInterval(state.timerHandle);
            state.timerHandle = null;
        }
    }

    function updateTimerView() {
        if (state.remainingSeconds == null) return;
        els.runnerTimer.textContent = formatClock(state.remainingSeconds);
        els.runnerTimer.classList.toggle("timer-urgent", state.remainingSeconds <= 60);
    }

    function renderQuestionDots() {
        els.questionDots.innerHTML = "";
        let activeBtn = null;
        state.runQuestions.forEach((q, idx) => {
            const btn = document.createElement("button");
            btn.type = "button";
            btn.className = "q-dot";
            if (idx === state.currentIndex) {
                btn.classList.add("is-current");
                activeBtn = btn;
            } else if (isQuestionAnswered(q)) {
                btn.classList.add("is-answered");
            }
            btn.textContent = String(idx + 1);
            btn.addEventListener("click", () => {
                state.currentIndex = idx;
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                renderCurrentQuestion();
            });
            els.questionDots.appendChild(btn);
        });
        if (activeBtn && typeof activeBtn.scrollIntoView === "function") {
            try {
                activeBtn.scrollIntoView({ behavior: "auto", inline: "center", block: "nearest" });
            } catch (e) {
                // Игнорируем в старых браузерах
            }
        }
    }

    function renderCurrentQuestion() {
        const q = state.runQuestions[state.currentIndex];
        if (!q) return;
        const ans = ensureInitialAnswer(q);
        const total = state.runQuestions.length;

        els.runnerProgressLabel.textContent = "Вопрос " + (state.currentIndex + 1) + " из " + total;
        els.runnerProgressBar.style.width = Math.round(((state.currentIndex + 1) / total) * 100) + "%";
        els.questionNumLabel.textContent = "Вопрос " + (state.currentIndex + 1);
        els.questionPointsLabel.textContent = pluralPoints(q.points || 1);
        els.questionText.textContent = q.displayText;

        const mediaSrc = q.mediaFileName && state.activeRecord.mediaMap
            ? state.activeRecord.mediaMap[q.mediaFileName]
            : null;
        if (mediaSrc) {
            els.questionMediaImg.src = mediaSrc;
            els.modalZoomImg.src = mediaSrc;
            els.questionMediaWrap.classList.remove("hidden");
        } else {
            els.questionMediaImg.removeAttribute("src");
            els.questionMediaWrap.classList.add("hidden");
        }

        els.questionAnswerArea.innerHTML = "";
        renderAnswerWidget(q, ans);
        renderQuestionDots();
        renderFeedback(q);

        els.btnPrev.disabled = state.currentIndex === 0;
        els.btnNext.textContent = state.currentIndex === total - 1 ? "Завершить" : "Далее";
    }

    function renderAnswerWidget(q, ans) {
        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            const isSingle = q.type === "SINGLE_CHOICE";
            q.displayOptions.forEach((opt) => {
                const btn = document.createElement("button");
                btn.type = "button";
                btn.className = "option-card";
                if (ans.selectedOptionIds.indexOf(opt.id) >= 0) btn.classList.add("is-selected");

                const marker = document.createElement("span");
                marker.className = "option-marker " + (isSingle ? "option-marker-radio" : "option-marker-check");

                const label = document.createElement("span");
                label.textContent = opt.text;

                btn.appendChild(marker);
                btn.appendChild(label);
                btn.addEventListener("click", () => {
                    if (isSingle) {
                        ans.selectedOptionIds = [opt.id];
                    } else {
                        const pos = ans.selectedOptionIds.indexOf(opt.id);
                        if (pos >= 0) ans.selectedOptionIds.splice(pos, 1);
                        else ans.selectedOptionIds.push(opt.id);
                    }
                    delete state.checkedMap[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                });
                els.questionAnswerArea.appendChild(btn);
            });
            return;
        }

        if (q.type === "TEXT_INPUT" || q.type === "NUMBER_INPUT") {
            const input = document.createElement("input");
            input.type = "text";
            input.className = "text-input";
            input.value = ans.textAnswer || "";
            input.placeholder = q.type === "NUMBER_INPUT" ? "Введите число" : "Введите ответ";
            if (q.type === "NUMBER_INPUT") input.setAttribute("inputmode", "decimal");
            input.addEventListener("input", (e) => {
                ans.textAnswer = e.target.value;
                delete state.checkedMap[q.id];
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                els.freeFeedbackBox.classList.add("hidden");
                renderQuestionDots();
            });
            els.questionAnswerArea.appendChild(input);
            return;
        }

        if (q.type === "ORDERING") {
            const map = {};
            q.displayOptions.forEach((o) => { map[o.id] = o; });
            ans.orderedOptionIds.forEach((optId, idx) => {
                const opt = map[optId];
                if (!opt) return;
                const row = document.createElement("div");
                row.className = "ordering-row";

                const num = document.createElement("div");
                num.className = "ordering-num";
                num.textContent = String(idx + 1);

                const text = document.createElement("div");
                text.className = "ordering-text";
                text.textContent = opt.text;

                const ctrls = document.createElement("div");
                ctrls.className = "ordering-controls";

                const upBtn = document.createElement("button");
                upBtn.type = "button";
                upBtn.className = "btn-icon-square";
                upBtn.textContent = "↑";
                upBtn.setAttribute("aria-label", "Выше");
                upBtn.disabled = idx === 0;
                upBtn.addEventListener("click", () => {
                    const tmp = ans.orderedOptionIds[idx - 1];
                    ans.orderedOptionIds[idx - 1] = ans.orderedOptionIds[idx];
                    ans.orderedOptionIds[idx] = tmp;
                    delete state.checkedMap[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                });

                const downBtn = document.createElement("button");
                downBtn.type = "button";
                downBtn.className = "btn-icon-square";
                downBtn.textContent = "↓";
                downBtn.setAttribute("aria-label", "Ниже");
                downBtn.disabled = idx === ans.orderedOptionIds.length - 1;
                downBtn.addEventListener("click", () => {
                    const tmp = ans.orderedOptionIds[idx + 1];
                    ans.orderedOptionIds[idx + 1] = ans.orderedOptionIds[idx];
                    ans.orderedOptionIds[idx] = tmp;
                    delete state.checkedMap[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                });

                ctrls.appendChild(upBtn);
                ctrls.appendChild(downBtn);
                row.appendChild(num);
                row.appendChild(text);
                row.appendChild(ctrls);
                els.questionAnswerArea.appendChild(row);
            });
            return;
        }

        if (q.type === "MATCHING") {
            (q.matchingPairs || []).forEach((leftPair) => {
                const row = document.createElement("div");
                row.className = "matching-row";

                const leftLabel = document.createElement("div");
                leftLabel.className = "matching-left";
                leftLabel.textContent = leftPair.left;

                const select = document.createElement("select");
                select.className = "select-input";

                const emptyOpt = document.createElement("option");
                emptyOpt.value = "";
                emptyOpt.textContent = "Выберите соответствие";
                select.appendChild(emptyOpt);

                q.matchingRight.forEach((rightItem) => {
                    const optEl = document.createElement("option");
                    optEl.value = rightItem.id;
                    optEl.textContent = rightItem.text;
                    if (ans.matchedPairs[leftPair.id] === rightItem.id) optEl.selected = true;
                    select.appendChild(optEl);
                });

                select.addEventListener("change", (e) => {
                    if (e.target.value) ans.matchedPairs[leftPair.id] = e.target.value;
                    else delete ans.matchedPairs[leftPair.id];
                    delete state.checkedMap[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    els.freeFeedbackBox.classList.add("hidden");
                    renderQuestionDots();
                });

                row.appendChild(leftLabel);
                row.appendChild(select);
                els.questionAnswerArea.appendChild(row);
            });
        }
    }

    function formatCorrectAnswer(q) {
        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            return (q.options || []).filter((o) => o.isCorrect).map((o) => o.text).join(", ");
        }
        if (q.type === "ORDERING") {
            return (q.options || []).map((o, idx) => (idx + 1) + ". " + o.text).join("; ");
        }
        if (q.type === "TEXT_INPUT") {
            return (q.correctTextAnswers || []).join(" / ");
        }
        if (q.type === "NUMBER_INPUT" && q.numberRange) {
            const min = q.numberRange.min;
            const max = q.numberRange.max;
            if (min != null && max != null && min !== max) return min + " .. " + max;
            if (min != null) return String(min);
            if (max != null) return String(max);
        }
        if (q.type === "MATCHING") {
            return (q.matchingPairs || []).map((p) => p.left + " -> " + p.right).join("; ");
        }
        return "";
    }

    function formatStudentAnswer(q, ans) {
        if (!ans) return "Нет ответа";
        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            if (!ans.selectedOptionIds.length) return "Нет ответа";
            const map = {};
            (q.options || []).forEach((o) => { map[o.id] = o.text; });
            return ans.selectedOptionIds.map((id) => map[id] || id).join(", ");
        }
        if (q.type === "TEXT_INPUT" || q.type === "NUMBER_INPUT") {
            return (ans.textAnswer && ans.textAnswer.trim()) ? ans.textAnswer.trim() : "Нет ответа";
        }
        if (q.type === "ORDERING") {
            const map = {};
            (q.options || []).forEach((o) => { map[o.id] = o.text; });
            return ans.orderedOptionIds.map((id, idx) => (idx + 1) + ". " + (map[id] || id)).join("; ");
        }
        if (q.type === "MATCHING") {
            const rMap = {};
            (q.matchingPairs || []).forEach((p) => { rMap[p.id] = p.right; });
            return (q.matchingPairs || []).map((p) => {
                const chosen = ans.matchedPairs[p.id];
                return p.left + " -> " + (chosen ? (rMap[chosen] || chosen) : "—");
            }).join("; ");
        }
        return "Нет ответа";
    }

    function renderFeedback(q) {
        if (state.freeWarning) {
            const isEgg = state.freeWarning === "EASTER_EGG";
            els.freeFeedbackBox.className = "feedback-box " + (isEgg ? "is-wrong" : "is-warning");
            els.freeFeedbackTitle.textContent = isEgg
                ? "Пошёл нахуй, крестьянин кривозубый"
                : "Сначала нужно ответить на вопрос";
            els.freeFeedbackCorrect.classList.add("hidden");
            els.freeFeedbackExplanation.classList.add("hidden");
            return;
        }
        const res = state.checkedMap[q.id];
        if (!res) {
            els.freeFeedbackBox.classList.add("hidden");
            return;
        }
        els.freeFeedbackBox.className = "feedback-box " + (res.isCorrect ? "is-correct" : "is-wrong");
        let title = res.isCorrect ? "Верно" : "Есть ошибка";
        if (res.isCorrect && res.matchReason === "TYPO_TOLERANT") {
            title = "Зачтено с учётом опечатки";
        } else if (res.isCorrect && res.matchReason === "STEMMED") {
            title = "Зачтено";
        }
        els.freeFeedbackTitle.textContent = title;

        const corrText = formatCorrectAnswer(q);
        if (!res.isCorrect && corrText) {
            els.freeFeedbackCorrect.textContent = "Правильный ответ: " + corrText;
            els.freeFeedbackCorrect.classList.remove("hidden");
        } else {
            els.freeFeedbackCorrect.classList.add("hidden");
        }

        if (q.explanation) {
            els.freeFeedbackExplanation.textContent = "Пояснение: " + q.explanation;
            els.freeFeedbackExplanation.classList.remove("hidden");
        } else {
            els.freeFeedbackExplanation.classList.add("hidden");
        }
    }

    async function finishRun() {
        stopTimer();
        const testDoc = state.activeRecord.test;
        const attemptSummary = grader.grade(testDoc, state.answers, state.runQuestions);

        const reviewEntries = state.runQuestions.map((q, idx) => {
            const checkRes = attemptSummary.questionResults[idx];
            return {
                index: idx + 1,
                questionText: q.displayText || q.text,
                isCorrect: checkRes.isCorrect,
                needsManualReview: checkRes.needsManualReview,
                studentAnswerText: formatStudentAnswer(q, state.answers[q.id]),
                correctAnswerText: formatCorrectAnswer(q),
                explanation: q.explanation || ""
            };
        });

        const attemptRecord = {
            id: createSimpleId("att"),
            testId: testDoc.id,
            testTitle: testDoc.title,
            subject: testDoc.subject,
            finishedAt: Date.now(),
            earnedPoints: attemptSummary.earnedPoints,
            maxPoints: attemptSummary.maxPoints,
            percentage: attemptSummary.percentage,
            grade: attemptSummary.grade,
            passed: attemptSummary.passed,
            hasManualReview: reviewEntries.some((e) => e.needsManualReview),
            reviewEntries
        };

        await storage.saveAttempt(attemptRecord);
        await refreshLibraryAndHistory();
        openResultView(attemptRecord);
    }

    function openResultView(attemptRecord) {
        els.headerTitle.textContent = attemptRecord.testTitle || "Результат";
        els.resultStatusBadge.textContent = attemptRecord.passed ? "Зачёт" : "Не сдан";
        els.resultStatusBadge.className = "badge " + (attemptRecord.passed ? "badge-success" : "badge-error");
        els.resultManualBadge.classList.toggle("hidden", !attemptRecord.hasManualReview);

        els.resultGradeBox.textContent = String(attemptRecord.grade);
        els.resultGradeBox.className = "result-grade-circle" + (attemptRecord.passed ? "" : " is-fail");
        els.resultScoreLine.textContent = attemptRecord.earnedPoints + " из " + attemptRecord.maxPoints + " баллов";
        els.resultPercentLine.textContent = attemptRecord.percentage + "%";

        state.lastReviewEntries = attemptRecord.reviewEntries || [];
        state.reviewFilter = "all";
        updateReviewFilterButtons();
        renderReviewList();
        showView("result");
    }

    function updateReviewFilterButtons() {
        els.btnFilterAll.classList.toggle("is-active", state.reviewFilter === "all");
        els.btnFilterErrors.classList.toggle("is-active", state.reviewFilter === "errors");
    }

    function renderReviewList() {
        els.resultReviewList.innerHTML = "";
        const items = state.reviewFilter === "errors"
            ? state.lastReviewEntries.filter((e) => !e.isCorrect)
            : state.lastReviewEntries;

        if (!items.length) {
            const empty = document.createElement("div");
            empty.className = "card empty-state";
            empty.textContent = state.reviewFilter === "errors"
                ? "Ошибок нет"
                : "Список вопросов пуст";
            els.resultReviewList.appendChild(empty);
            return;
        }

        items.forEach((entry) => {
            const card = document.createElement("div");
            card.className = "review-item";

            const header = document.createElement("div");
            header.className = "review-item-header";

            const num = document.createElement("strong");
            num.textContent = "Вопрос " + entry.index;

            const badge = document.createElement("span");
            badge.className = "badge " + (entry.isCorrect ? "badge-success" : "badge-error");
            badge.textContent = entry.isCorrect ? "Верно" : "Ошибка";

            header.appendChild(num);
            header.appendChild(badge);
            card.appendChild(header);

            const qEl = document.createElement("div");
            qEl.className = "review-item-question";
            qEl.textContent = entry.questionText;
            card.appendChild(qEl);

            const sEl = document.createElement("div");
            sEl.className = "review-item-line";
            sEl.textContent = "Ваш ответ: " + entry.studentAnswerText;
            card.appendChild(sEl);

            if (!entry.isCorrect && entry.correctAnswerText) {
                const cEl = document.createElement("div");
                cEl.className = "review-item-line";
                cEl.textContent = "Правильный ответ: " + entry.correctAnswerText;
                card.appendChild(cEl);
            }

            if (entry.explanation) {
                const expEl = document.createElement("div");
                expEl.className = "review-item-line";
                expEl.textContent = "Пояснение: " + entry.explanation;
                card.appendChild(expEl);
            }

            els.resultReviewList.appendChild(card);
        });
    }

    function renderSavedTests() {
        els.testsList.innerHTML = "";
        if (!state.savedTests.length) {
            const empty = document.createElement("div");
            empty.className = "card empty-state";
            empty.textContent = "Сохранённых тестов пока нет. Нажмите «Открыть файл», чтобы добавить тест.";
            els.testsList.appendChild(empty);
            return;
        }

        state.savedTests.forEach((rec) => {
            const card = document.createElement("div");
            card.className = "card test-item-card";

            const title = document.createElement("h3");
            title.className = "test-item-title";
            title.textContent = rec.test.title;

            const meta = document.createElement("div");
            meta.className = "test-item-meta";
            const qCount = (rec.test.questions || []).length;
            meta.textContent = (rec.test.subject || "Тест") + " · " + pluralQuestions(qCount);

            const actions = document.createElement("div");
            actions.className = "card-actions-row";

            const startBtn = document.createElement("button");
            startBtn.type = "button";
            startBtn.className = "btn btn-primary";
            startBtn.textContent = "Начать";
            startBtn.addEventListener("click", () => startTestRecord(rec));

            const delBtn = document.createElement("button");
            delBtn.type = "button";
            delBtn.className = "btn btn-danger-outline";
            delBtn.textContent = "Удалить";
            delBtn.addEventListener("click", () => {
                state.pendingDeleteId = rec.id;
                els.deleteModalText.textContent = "Тест «" + rec.test.title + "» будет удалён с устройства.";
                els.deleteModal.classList.remove("hidden");
            });

            actions.appendChild(startBtn);
            actions.appendChild(delBtn);
            card.appendChild(title);
            card.appendChild(meta);
            card.appendChild(actions);
            els.testsList.appendChild(card);
        });
    }

    function renderAttemptsHistory() {
        els.historyList.innerHTML = "";
        if (!state.attempts.length) {
            const empty = document.createElement("div");
            empty.className = "card empty-state";
            empty.textContent = "История тренировок пока пуста.";
            els.historyList.appendChild(empty);
            return;
        }

        state.attempts.forEach((att) => {
            const card = document.createElement("div");
            card.className = "card history-item-card";

            const title = document.createElement("h3");
            title.className = "test-item-title";
            title.textContent = att.testTitle || "Тест";

            const meta = document.createElement("div");
            meta.className = "test-item-meta";
            meta.textContent = formatDate(att.finishedAt) + " · Оценка " + att.grade + " (" + att.percentage + "%)";

            const openBtn = document.createElement("button");
            openBtn.type = "button";
            openBtn.className = "btn btn-secondary btn-full";
            openBtn.textContent = "Открыть";
            openBtn.addEventListener("click", () => {
                state.activeRecord = state.savedTests.find((t) => t.id === att.testId) || null;
                els.btnRetryTest.classList.toggle("hidden", !state.activeRecord);
                openResultView(att);
            });

            card.appendChild(title);
            card.appendChild(meta);
            card.appendChild(openBtn);
            els.historyList.appendChild(card);
        });
    }

    async function refreshLibraryAndHistory() {
        try {
            state.savedTests = await storage.getAllTests();
            state.attempts = await storage.getAllAttempts();
        } catch (e) {
            state.savedTests = [];
            state.attempts = [];
        }
        renderSavedTests();
        renderAttemptsHistory();
    }

    function initListeners() {
        els.tabTests.addEventListener("click", () => setTab("tests"));
        els.tabHistory.addEventListener("click", () => setTab("history"));

        els.fileInput.addEventListener("click", () => {
            els.fileInput.value = "";
        });

        els.btnOpenFile.addEventListener("keydown", (e) => {
            if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                els.fileInput.value = "";
                els.fileInput.click();
            }
        });

        els.fileInput.addEventListener("change", async (e) => {
            const file = e.target.files && e.target.files[0];
            if (!file) return;
            try {
                await importSelectedFile(file);
            } catch (err) {
                showImportError(err.message || "Не удалось открыть выбранный файл");
            }
        });

        els.btnPrev.addEventListener("click", () => {
            if (state.currentIndex > 0) {
                state.currentIndex--;
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                renderCurrentQuestion();
            }
        });

        els.btnCheckFree.addEventListener("click", () => {
            const q = state.runQuestions[state.currentIndex];
            if (!q) return;
            if (!isQuestionAnswered(q)) {
                state.emptyCheckCount++;
                if (state.emptyCheckCount >= 3) {
                    state.freeWarning = "EASTER_EGG";
                    els.warningModalText.textContent = "Пошёл нахуй, крестьянин кривозубый";
                    els.warningModal.classList.remove("hidden");
                } else {
                    state.freeWarning = "ANSWER_FIRST";
                }
                renderFeedback(q);
                return;
            }
            state.emptyCheckCount = 0;
            state.freeWarning = null;
            const allowTypos = state.activeRecord.test.settings
                ? state.activeRecord.test.settings.allowTypos !== false
                : true;
            state.checkedMap[q.id] = answerChecker.check(q, state.answers[q.id], allowTypos);
            renderFeedback(q);
        });

        els.btnNext.addEventListener("click", () => {
            if (state.currentIndex < state.runQuestions.length - 1) {
                state.currentIndex++;
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                renderCurrentQuestion();
            } else {
                finishRun();
            }
        });

        els.btnExitRunner.addEventListener("click", () => {
            stopTimer();
            els.headerTitle.textContent = "Самоподготовка";
            showView("home");
        });

        els.btnBackToLibrary.addEventListener("click", () => {
            els.headerTitle.textContent = "Самоподготовка";
            els.btnRetryTest.classList.remove("hidden");
            showView("home");
        });

        els.btnRetryTest.addEventListener("click", () => {
            if (state.activeRecord) {
                startTestRecord(state.activeRecord);
            }
        });

        els.btnFilterAll.addEventListener("click", () => {
            state.reviewFilter = "all";
            updateReviewFilterButtons();
            renderReviewList();
        });

        els.btnFilterErrors.addEventListener("click", () => {
            state.reviewFilter = "errors";
            updateReviewFilterButtons();
            renderReviewList();
        });

        els.btnDeleteCancel.addEventListener("click", () => {
            state.pendingDeleteId = null;
            els.deleteModal.classList.add("hidden");
        });

        els.btnDeleteConfirm.addEventListener("click", async () => {
            if (state.pendingDeleteId) {
                await storage.deleteTest(state.pendingDeleteId);
                state.pendingDeleteId = null;
                await refreshLibraryAndHistory();
            }
            els.deleteModal.classList.add("hidden");
        });

        els.btnWarningOk.addEventListener("click", () => {
            els.warningModal.classList.add("hidden");
        });
        els.warningModal.addEventListener("click", (e) => {
            if (e.target === els.warningModal) els.warningModal.classList.add("hidden");
        });

        els.questionMediaImg.addEventListener("click", () => els.imageModal.classList.remove("hidden"));
        els.btnZoomImage.addEventListener("click", () => els.imageModal.classList.remove("hidden"));
        els.btnCloseImageModal.addEventListener("click", () => els.imageModal.classList.add("hidden"));
        els.imageModal.addEventListener("click", (e) => {
            if (e.target === els.imageModal) els.imageModal.classList.add("hidden");
        });
    }

    async function bootstrap() {
        if ("serviceWorker" in navigator) {
            navigator.serviceWorker.register("./sw.js").catch(() => {});
        }
        initListeners();
        await refreshLibraryAndHistory();
        showView("home");
    }

    bootstrap();
})();
