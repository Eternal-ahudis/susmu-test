(function () {
    "use strict";

    var STORAGE_DEVICE_ID = "susmu_web_device_id";
    var STORAGE_ACTIVE_SESSION = "susmu_web_active_session";
    var STORAGE_PENDING_SUBMIT = "susmu_web_pending_submit";

    var state = {
        deviceId: getOrCreateDeviceId(),
        session: null,
        payload: null,
        answers: {},
        violations: [],
        checkedFreeQuestions: {},
        freeWarning: null,
        emptyCheckCount: 0,
        currentIndex: 0,
        remainingSeconds: null,
        timerHandle: null,
        ws: null,
        wsReconnectHandle: null,
        wakeLock: null,
        isSubmitting: false,
        isFinished: false,
        lastViolationAt: 0,
        lastResult: null,
        lastSubmittedPayload: null
    };

    var els = {
        headerTitle: document.getElementById("headerTitle"),
        viewJoin: document.getElementById("viewJoin"),
        viewRunner: document.getElementById("viewRunner"),
        viewResult: document.getElementById("viewResult"),
        pendingRetryBanner: document.getElementById("pendingRetryBanner"),
        btnRetryPendingGlobal: document.getElementById("btnRetryPendingGlobal"),
        joinForm: document.getElementById("joinForm"),
        inputName: document.getElementById("inputName"),
        inputGroup: document.getElementById("inputGroup"),
        inputPin: document.getElementById("inputPin"),
        joinError: document.getElementById("joinError"),
        btnJoin: document.getElementById("btnJoin"),
        runnerTestTitle: document.getElementById("runnerTestTitle"),
        runnerProgressLabel: document.getElementById("runnerProgressLabel"),
        runnerModeBadge: document.getElementById("runnerModeBadge"),
        runnerTimer: document.getElementById("runnerTimer"),
        runnerProgressBar: document.getElementById("runnerProgressBar"),
        questionDots: document.getElementById("questionDots"),
        examWarningToast: document.getElementById("examWarningToast"),
        examWarningText: document.getElementById("examWarningText"),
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
        btnFinishEarly: document.getElementById("btnFinishEarly"),
        resultOfflineCard: document.getElementById("resultOfflineCard"),
        resultRetryError: document.getElementById("resultRetryError"),
        btnRetrySubmit: document.getElementById("btnRetrySubmit"),
        resultSummaryCard: document.getElementById("resultSummaryCard"),
        resultStatusBadge: document.getElementById("resultStatusBadge"),
        resultManualBadge: document.getElementById("resultManualBadge"),
        resultGradeBox: document.getElementById("resultGradeBox"),
        resultScoreLine: document.getElementById("resultScoreLine"),
        resultPercentLine: document.getElementById("resultPercentLine"),
        resultStudentMeta: document.getElementById("resultStudentMeta"),
        resultManualHint: document.getElementById("resultManualHint"),
        btnDone: document.getElementById("btnDone"),
        resultReviewSection: document.getElementById("resultReviewSection"),
        resultReviewList: document.getElementById("resultReviewList"),
        confirmModal: document.getElementById("confirmModal"),
        confirmMessage: document.getElementById("confirmMessage"),
        btnConfirmCancel: document.getElementById("btnConfirmCancel"),
        btnConfirmSubmit: document.getElementById("btnConfirmSubmit"),
        warningModal: document.getElementById("warningModal"),
        warningModalText: document.getElementById("warningModalText"),
        btnWarningOk: document.getElementById("btnWarningOk"),
        imageModal: document.getElementById("imageModal"),
        modalZoomImg: document.getElementById("modalZoomImg"),
        btnCloseImageModal: document.getElementById("btnCloseImageModal")
    };

    function getOrCreateDeviceId() {
        try {
            var existing = localStorage.getItem(STORAGE_DEVICE_ID);
            if (existing) return existing;
            var created = "web_" + Math.random().toString(36).slice(2) + "_" + Date.now().toString(36);
            localStorage.setItem(STORAGE_DEVICE_ID, created);
            return created;
        } catch (e) {
            return "web_" + Math.random().toString(36).slice(2) + "_" + Date.now().toString(36);
        }
    }

    function safeReadJson(key) {
        try {
            var raw = localStorage.getItem(key);
            return raw ? JSON.parse(raw) : null;
        } catch (e) {
            return null;
        }
    }

    function safeWriteJson(key, value) {
        try {
            if (value == null) {
                localStorage.removeItem(key);
            } else {
                localStorage.setItem(key, JSON.stringify(value));
            }
        } catch (e) {
            // Игнорируем переполнение хранилища
        }
    }

    function showView(viewName) {
        els.viewJoin.classList.add("hidden");
        els.viewRunner.classList.add("hidden");
        els.viewResult.classList.add("hidden");
        if (viewName === "join") els.viewJoin.classList.remove("hidden");
        if (viewName === "runner") els.viewRunner.classList.remove("hidden");
        if (viewName === "result") els.viewResult.classList.remove("hidden");
    }

    function showJoinError(message) {
        if (!message) {
            els.joinError.classList.add("hidden");
            els.joinError.textContent = "";
        } else {
            els.joinError.textContent = message;
            els.joinError.classList.remove("hidden");
        }
    }

    function pluralPoints(points) {
        var n = Math.abs(points) % 100;
        var n1 = n % 10;
        if (n > 10 && n < 20) return points + " баллов";
        if (n1 > 1 && n1 < 5) return points + " балла";
        if (n1 === 1) return points + " балл";
        return points + " баллов";
    }

    function formatClock(totalSeconds) {
        var s = Math.max(0, Math.floor(totalSeconds));
        var mins = Math.floor(s / 60);
        var secs = s % 60;
        return String(mins).padStart(2, "0") + ":" + String(secs).padStart(2, "0");
    }

    function isExamActive() {
        return Boolean(
            state.payload &&
            state.payload.mode === "EXAM" &&
            !state.isFinished &&
            !els.viewRunner.classList.contains("hidden")
        );
    }

    function persistDraftState() {
        if (!state.session) return;
        safeWriteJson(STORAGE_ACTIVE_SESSION, {
            session: state.session,
            answers: state.answers,
            violations: state.violations,
            currentIndex: state.currentIndex,
            remainingSeconds: state.remainingSeconds,
            savedAt: Date.now()
        });
    }

    function clearDraftState() {
        safeWriteJson(STORAGE_ACTIVE_SESSION, null);
    }

    function syncPendingBanner() {
        var pending = safeReadJson(STORAGE_PENDING_SUBMIT);
        if (pending && pending.request && pending.attemptToken) {
            els.pendingRetryBanner.classList.remove("hidden");
        } else {
            els.pendingRetryBanner.classList.add("hidden");
        }
    }

    async function apiJoinSession(studentName, studentGroup, pinCode, existingToken) {
        var resp = await fetch("/api/v1/session/join", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                studentName: studentName,
                studentGroup: studentGroup,
                deviceId: state.deviceId,
                pinCode: pinCode || null,
                clientPlatform: "WEB_IOS",
                attemptToken: existingToken || null
            })
        });
        var data = await resp.json().catch(function () { return {}; });
        if (!resp.ok) {
            throw new Error(data.message || "Не удалось подключиться к тестированию");
        }
        return data;
    }

    async function apiFetchTest(attemptToken) {
        var resp = await fetch("/api/v1/session/test", {
            method: "GET",
            headers: { "Authorization": "Bearer " + attemptToken }
        });
        var data = await resp.json().catch(function () { return {}; });
        if (!resp.ok) {
            throw new Error(data.message || "Не удалось загрузить задания");
        }
        return data;
    }

    async function apiSubmitAttempt(attemptToken, submitRequest) {
        var resp = await fetch("/api/v1/session/submit", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Authorization": "Bearer " + attemptToken
            },
            body: JSON.stringify(submitRequest)
        });
        var data = await resp.json().catch(function () { return {}; });
        if (!resp.ok) {
            var err = new Error(data.message || "Ошибка отправки ответов");
            err.status = resp.status;
            throw err;
        }
        return data;
    }

    function ensureInitialAnswer(question) {
        if (state.answers[question.id]) return state.answers[question.id];
        var initial = {
            questionId: question.id,
            selectedOptionIds: [],
            orderedOptionIds: question.type === "ORDERING"
                ? question.options.map(function (o) { return o.id; })
                : [],
            matchedPairs: {},
            textAnswer: ""
        };
        state.answers[question.id] = initial;
        return initial;
    }

    function isQuestionAnswered(question) {
        var ans = state.answers[question.id];
        if (!ans) return false;
        switch (question.type) {
            case "SINGLE_CHOICE":
            case "MULTIPLE_CHOICE":
                return ans.selectedOptionIds.length > 0;
            case "TEXT_INPUT":
            case "NUMBER_INPUT":
                return Boolean(ans.textAnswer && ans.textAnswer.trim().length > 0);
            case "ORDERING":
                return ans.orderedOptionIds.length > 0;
            case "MATCHING":
                return question.matchingLeft.length > 0 &&
                    question.matchingLeft.every(function (item) {
                        return Boolean(ans.matchedPairs[item.id]);
                    });
            default:
                return false;
        }
    }

    function countAnsweredQuestions() {
        if (!state.payload) return 0;
        var count = 0;
        for (var i = 0; i < state.payload.questions.length; i++) {
            if (isQuestionAnswered(state.payload.questions[i])) count++;
        }
        return count;
    }

    function startSessionRunner(sessionInfo, payload, restoredDraft) {
        state.session = sessionInfo;
        state.payload = payload;
        state.isFinished = false;
        state.checkedFreeQuestions = {};
        state.freeWarning = null;
        state.emptyCheckCount = 0;
        state.answers = (restoredDraft && restoredDraft.answers) ? restoredDraft.answers : {};
        state.violations = (restoredDraft && Array.isArray(restoredDraft.violations)) ? restoredDraft.violations : [];
        state.currentIndex = (restoredDraft && typeof restoredDraft.currentIndex === "number")
            ? Math.min(restoredDraft.currentIndex, Math.max(0, payload.questions.length - 1))
            : 0;

        payload.questions.forEach(ensureInitialAnswer);

        if (payload.timeLimitSeconds != null) {
            if (restoredDraft && typeof restoredDraft.remainingSeconds === "number" && restoredDraft.savedAt) {
                var elapsed = Math.floor((Date.now() - restoredDraft.savedAt) / 1000);
                state.remainingSeconds = Math.max(0, restoredDraft.remainingSeconds - elapsed);
            } else {
                state.remainingSeconds = payload.timeLimitSeconds;
            }
        } else {
            state.remainingSeconds = null;
        }

        els.headerTitle.textContent = payload.subject || payload.title || "Тестирование";
        els.runnerTestTitle.textContent = payload.title;
        els.runnerModeBadge.textContent = payload.mode === "EXAM" ? "Экзамен" : "Тренировка";
        els.runnerModeBadge.className = payload.mode === "EXAM" ? "badge badge-warning" : "badge badge-success";
        els.btnCheckFree.classList.toggle("hidden", payload.mode !== "FREE");
        els.examWarningToast.classList.add("hidden");

        showView("runner");
        applyExamProtection(payload.mode === "EXAM");
        startTimer();
        connectWebSocket();
        renderCurrentQuestion();
        persistDraftState();
        sendProgressUpdate();
    }

    function applyExamProtection(enabled) {
        document.body.classList.toggle("exam-mode", enabled);
        if (enabled) {
            requestScreenWakeLock();
        } else {
            releaseScreenWakeLock();
        }
    }

    async function requestScreenWakeLock() {
        if (!("wakeLock" in navigator) || !isExamActive()) return;
        try {
            state.wakeLock = await navigator.wakeLock.request("screen");
        } catch (e) {
            // WakeLock может быть недоступен в текущей версии браузера
        }
    }

    function releaseScreenWakeLock() {
        if (state.wakeLock) {
            state.wakeLock.release().catch(function () {});
            state.wakeLock = null;
        }
    }

    function startTimer() {
        stopTimer();
        if (state.remainingSeconds == null) {
            els.runnerTimer.classList.add("hidden");
            return;
        }
        els.runnerTimer.classList.remove("hidden");
        updateTimerView();
        state.timerHandle = setInterval(function () {
            if (state.remainingSeconds == null || state.isFinished) return;
            state.remainingSeconds = Math.max(0, state.remainingSeconds - 1);
            updateTimerView();
            persistDraftState();
            if (state.remainingSeconds <= 0) {
                stopTimer();
                submitCurrentAttempt("Время вышло");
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

    function connectWebSocket() {
        disconnectWebSocket();
        if (!state.session || state.isFinished) return;
        var proto = window.location.protocol === "https:" ? "wss:" : "ws:";
        var wsUrl = proto + "//" + window.location.host + "/api/v1/ws/student?token=" + encodeURIComponent(state.session.attemptToken);
        try {
            var socket = new WebSocket(wsUrl);
            state.ws = socket;

            socket.onopen = function () {
                sendProgressUpdate();
                flushPendingViolationsOverWs();
            };

            socket.onmessage = function (event) {
                try {
                    var msg = JSON.parse(event.data);
                    if (msg && msg.type === "force_finish") {
                        submitCurrentAttempt(msg.reason || "Завершено преподавателем");
                    }
                } catch (e) {
                    // Некорректное сообщение пропускаем
                }
            };

            socket.onclose = function () {
                state.ws = null;
                if (!state.isFinished && state.session) {
                    state.wsReconnectHandle = setTimeout(connectWebSocket, 3000);
                }
            };
        } catch (e) {
            // Ошибка канала отслеживается переподключением
        }
    }

    function disconnectWebSocket() {
        if (state.wsReconnectHandle) {
            clearTimeout(state.wsReconnectHandle);
            state.wsReconnectHandle = null;
        }
        if (state.ws) {
            try {
                state.ws.onclose = null;
                state.ws.close();
            } catch (e) {
                // ignore
            }
            state.ws = null;
        }
    }

    function sendWsJson(obj) {
        if (state.ws && state.ws.readyState === WebSocket.OPEN) {
            try {
                state.ws.send(JSON.stringify(obj));
                return true;
            } catch (e) {
                return false;
            }
        }
        return false;
    }

    function sendProgressUpdate() {
        if (!state.session || !state.payload || state.isFinished) return;
        sendWsJson({
            type: "progress_update",
            sessionId: state.session.sessionId,
            attemptId: state.session.attemptId,
            studentName: state.session.studentName,
            answeredCount: countAnsweredQuestions(),
            totalQuestions: state.payload.questions.length,
            currentQuestionIndex: state.currentIndex,
            timestamp: Date.now()
        });
    }

    function recordViolation(violationType) {
        if (!isExamActive() || !state.session) return;
        var now = Date.now();
        if (now - state.lastViolationAt < 1500) return;
        state.lastViolationAt = now;

        var evt = {
            type: violationType,
            timestamp: now,
            questionIndex: state.currentIndex
        };
        state.violations.push(evt);
        persistDraftState();

        sendWsJson({
            type: "violation_alert",
            sessionId: state.session.sessionId,
            attemptId: state.session.attemptId,
            studentName: state.session.studentName,
            event: evt
        });

        els.examWarningText.textContent = "Зафиксирован выход с экрана экзамена. Преподаватель получил уведомление.";
        els.examWarningToast.classList.remove("hidden");
    }

    function flushPendingViolationsOverWs() {
        if (!state.session || !isExamActive() || state.violations.length === 0) return;
        // Повторно отправляем события только если преподаватель ещё не получил последние при разрыве связи
        var recent = state.violations[state.violations.length - 1];
        if (recent && Date.now() - recent.timestamp < 10000) {
            sendWsJson({
                type: "violation_alert",
                sessionId: state.session.sessionId,
                attemptId: state.session.attemptId,
                studentName: state.session.studentName,
                event: recent
            });
        }
    }

    function renderQuestionDots() {
        els.questionDots.innerHTML = "";
        var total = state.payload.questions.length;
        for (var i = 0; i < total; i++) {
            (function (idx) {
                var q = state.payload.questions[idx];
                var btn = document.createElement("button");
                btn.type = "button";
                btn.className = "q-dot";
                if (idx === state.currentIndex) btn.classList.add("is-current");
                else if (isQuestionAnswered(q)) btn.classList.add("is-answered");
                btn.textContent = String(idx + 1);
                btn.addEventListener("click", function () {
                    state.currentIndex = idx;
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                    persistDraftState();
                    sendProgressUpdate();
                });
                els.questionDots.appendChild(btn);
            })(i);
        }
    }

    function renderCurrentQuestion() {
        var questions = state.payload.questions;
        if (!questions || questions.length === 0) return;
        var q = questions[state.currentIndex];
        var ans = ensureInitialAnswer(q);
        var total = questions.length;

        els.runnerProgressLabel.textContent = "Вопрос " + (state.currentIndex + 1) + " из " + total;
        els.runnerProgressBar.style.width = Math.round(((state.currentIndex + 1) / total) * 100) + "%";
        els.questionNumLabel.textContent = "Вопрос " + (state.currentIndex + 1);
        els.questionPointsLabel.textContent = pluralPoints(q.points);
        els.questionText.textContent = q.text;

        if (q.mediaUrl && state.session) {
            var sep = q.mediaUrl.indexOf("?") >= 0 ? "&" : "?";
            var src = q.mediaUrl + sep + "token=" + encodeURIComponent(state.session.attemptToken);
            els.questionMediaImg.src = src;
            els.modalZoomImg.src = src;
            els.questionMediaWrap.classList.remove("hidden");
        } else {
            els.questionMediaImg.removeAttribute("src");
            els.questionMediaWrap.classList.add("hidden");
        }

        els.questionAnswerArea.innerHTML = "";
        renderAnswerWidget(q, ans);

        renderQuestionDots();
        renderFreeFeedback(q);

        els.btnPrev.disabled = state.currentIndex === 0;
        var isLast = state.currentIndex === total - 1;
        els.btnNext.textContent = isLast ? "Завершить" : "Далее";
        els.btnFinishEarly.classList.toggle("hidden", isLast);
    }

    function renderAnswerWidget(q, ans) {
        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            var isSingle = q.type === "SINGLE_CHOICE";
            q.options.forEach(function (opt) {
                var btn = document.createElement("button");
                btn.type = "button";
                btn.className = "option-card";
                var selected = ans.selectedOptionIds.indexOf(opt.id) >= 0;
                if (selected) btn.classList.add("is-selected");

                var marker = document.createElement("span");
                marker.className = "option-marker " + (isSingle ? "option-marker-radio" : "option-marker-check");

                var label = document.createElement("span");
                label.textContent = opt.text;

                btn.appendChild(marker);
                btn.appendChild(label);
                btn.addEventListener("click", function () {
                    if (isSingle) {
                        ans.selectedOptionIds = [opt.id];
                    } else {
                        var pos = ans.selectedOptionIds.indexOf(opt.id);
                        if (pos >= 0) {
                            ans.selectedOptionIds.splice(pos, 1);
                        } else {
                            ans.selectedOptionIds.push(opt.id);
                        }
                    }
                    delete state.checkedFreeQuestions[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                    persistDraftState();
                    sendProgressUpdate();
                });
                els.questionAnswerArea.appendChild(btn);
            });
            return;
        }

        if (q.type === "TEXT_INPUT" || q.type === "NUMBER_INPUT") {
            var input = document.createElement("input");
            input.type = "text";
            input.className = "text-input";
            input.value = ans.textAnswer || "";
            input.placeholder = q.type === "NUMBER_INPUT" ? "Введите число" : "Введите ответ";
            if (q.type === "NUMBER_INPUT") {
                input.setAttribute("inputmode", "decimal");
            }
            input.setAttribute("autocomplete", "off");
            input.setAttribute("autocorrect", "off");
            input.setAttribute("spellcheck", "false");
            input.addEventListener("input", function (e) {
                ans.textAnswer = e.target.value;
                delete state.checkedFreeQuestions[q.id];
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                els.freeFeedbackBox.classList.add("hidden");
                renderQuestionDots();
                persistDraftState();
            });
            input.addEventListener("blur", function () {
                sendProgressUpdate();
            });
            els.questionAnswerArea.appendChild(input);
            return;
        }

        if (q.type === "ORDERING") {
            var optionMap = {};
            q.options.forEach(function (o) { optionMap[o.id] = o; });
            if (ans.orderedOptionIds.length !== q.options.length) {
                ans.orderedOptionIds = q.options.map(function (o) { return o.id; });
            }

            ans.orderedOptionIds.forEach(function (optId, idx) {
                var opt = optionMap[optId];
                if (!opt) return;
                var row = document.createElement("div");
                row.className = "ordering-row";

                var num = document.createElement("div");
                num.className = "ordering-num";
                num.textContent = String(idx + 1);

                var text = document.createElement("div");
                text.className = "ordering-text";
                text.textContent = opt.text;

                var ctrls = document.createElement("div");
                ctrls.className = "ordering-controls";

                var upBtn = document.createElement("button");
                upBtn.type = "button";
                upBtn.className = "btn-icon-square";
                upBtn.textContent = "↑";
                upBtn.setAttribute("aria-label", "Выше");
                upBtn.disabled = idx === 0;
                upBtn.addEventListener("click", function () {
                    var tmp = ans.orderedOptionIds[idx - 1];
                    ans.orderedOptionIds[idx - 1] = ans.orderedOptionIds[idx];
                    ans.orderedOptionIds[idx] = tmp;
                    delete state.checkedFreeQuestions[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                    persistDraftState();
                    sendProgressUpdate();
                });

                var downBtn = document.createElement("button");
                downBtn.type = "button";
                downBtn.className = "btn-icon-square";
                downBtn.textContent = "↓";
                downBtn.setAttribute("aria-label", "Ниже");
                downBtn.disabled = idx === ans.orderedOptionIds.length - 1;
                downBtn.addEventListener("click", function () {
                    var tmp = ans.orderedOptionIds[idx + 1];
                    ans.orderedOptionIds[idx + 1] = ans.orderedOptionIds[idx];
                    ans.orderedOptionIds[idx] = tmp;
                    delete state.checkedFreeQuestions[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    renderCurrentQuestion();
                    persistDraftState();
                    sendProgressUpdate();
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
            q.matchingLeft.forEach(function (leftItem) {
                var row = document.createElement("div");
                row.className = "matching-row";

                var leftLabel = document.createElement("div");
                leftLabel.className = "matching-left";
                leftLabel.textContent = leftItem.text;

                var select = document.createElement("select");
                select.className = "select-input";

                var placeholderOpt = document.createElement("option");
                placeholderOpt.value = "";
                placeholderOpt.textContent = "Выберите соответствие";
                select.appendChild(placeholderOpt);

                q.matchingRight.forEach(function (rightItem) {
                    var optEl = document.createElement("option");
                    optEl.value = rightItem.id;
                    optEl.textContent = rightItem.text;
                    if (ans.matchedPairs[leftItem.id] === rightItem.id) {
                        optEl.selected = true;
                    }
                    select.appendChild(optEl);
                });

                select.addEventListener("change", function (e) {
                    if (e.target.value) {
                        ans.matchedPairs[leftItem.id] = e.target.value;
                    } else {
                        delete ans.matchedPairs[leftItem.id];
                    }
                    delete state.checkedFreeQuestions[q.id];
                    state.freeWarning = null;
                    state.emptyCheckCount = 0;
                    els.freeFeedbackBox.classList.add("hidden");
                    renderQuestionDots();
                    persistDraftState();
                    sendProgressUpdate();
                });

                row.appendChild(leftLabel);
                row.appendChild(select);
                els.questionAnswerArea.appendChild(row);
            });
        }
    }

    function findAnswerKey(questionId) {
        if (!state.payload || !Array.isArray(state.payload.answerKeys)) return null;
        for (var i = 0; i < state.payload.answerKeys.length; i++) {
            if (state.payload.answerKeys[i].questionId === questionId) {
                return state.payload.answerKeys[i];
            }
        }
        return null;
    }

    function formatCorrectAnswerText(q, key) {
        if (!key) return "";
        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            var optMap = {};
            q.options.forEach(function (o) { optMap[o.id] = o.text; });
            return key.correctOptionIds.map(function (id) { return optMap[id] || id; }).join(", ");
        }
        if (q.type === "ORDERING") {
            var orderMap = {};
            q.options.forEach(function (o) { orderMap[o.id] = o.text; });
            return key.correctOptionIds.map(function (id, idx) { return (idx + 1) + ". " + (orderMap[id] || id); }).join("; ");
        }
        if (q.type === "TEXT_INPUT") {
            return (key.correctTextAnswers || []).join(" / ");
        }
        if (q.type === "NUMBER_INPUT" && key.numberRange) {
            var min = key.numberRange.min;
            var max = key.numberRange.max;
            if (min != null && max != null && min !== max) return min + " .. " + max;
            if (min != null) return String(min);
            if (max != null) return String(max);
        }
        if (q.type === "MATCHING") {
            var rightMap = {};
            q.matchingRight.forEach(function (r) { rightMap[r.id] = r.text; });
            return q.matchingLeft.map(function (l) {
                var targetId = key.correctMatchingPairs ? key.correctMatchingPairs[l.id] : "";
                return l.text + " -> " + (rightMap[targetId] || targetId);
            }).join("; ");
        }
        return "";
    }

    function evaluateFreeQuestion(q) {
        var key = findAnswerKey(q.id);
        var ans = state.answers[q.id];
        if (!key || !ans) return false;

        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            var a = ans.selectedOptionIds.slice().sort().join("|");
            var b = key.correctOptionIds.slice().sort().join("|");
            return b.length > 0 && a === b;
        }
        if (q.type === "ORDERING") {
            return key.correctOptionIds.length > 0 &&
                JSON.stringify(ans.orderedOptionIds) === JSON.stringify(key.correctOptionIds);
        }
        if (q.type === "MATCHING") {
            var pairs = key.correctMatchingPairs || {};
            var keys = Object.keys(pairs);
            return keys.length > 0 && keys.every(function (k) {
                return ans.matchedPairs[k] === pairs[k];
            });
        }
        if (q.type === "NUMBER_INPUT" && key.numberRange) {
            var raw = (ans.textAnswer || "").trim().replace(/\s+/g, "").replace(",", ".");
            var val = Number(raw);
            if (!raw || !Number.isFinite(val)) return false;
            var min = key.numberRange.min;
            var max = key.numberRange.max;
            if (min != null && max != null && Math.abs(min - max) <= 1e-9) {
                return Math.abs(val - min) <= 1e-9;
            }
            return (min == null || val >= min - 1e-9) && (max == null || val <= max + 1e-9);
        }
        if (q.type === "TEXT_INPUT") {
            var normStudent = (ans.textAnswer || "").trim().toLowerCase().replace(/ё/g, "е").replace(/\s+/g, " ");
            return (key.correctTextAnswers || []).some(function (ref) {
                return ref.trim().toLowerCase().replace(/ё/g, "е").replace(/\s+/g, " ") === normStudent;
            });
        }
        return false;
    }

    function renderFreeFeedback(q) {
        if (!state.payload || state.payload.mode !== "FREE") {
            els.freeFeedbackBox.classList.add("hidden");
            return;
        }
        if (state.freeWarning) {
            var isEgg = state.freeWarning === "EASTER_EGG";
            els.freeFeedbackBox.className = "feedback-box " + (isEgg ? "is-wrong" : "is-warning");
            els.freeFeedbackTitle.textContent = isEgg
                ? "Пошёл нахуй, крестьянин кривозубый"
                : "Сначала нужно ответить на вопрос";
            els.freeFeedbackCorrect.classList.add("hidden");
            els.freeFeedbackExplanation.classList.add("hidden");
            return;
        }
        if (!state.checkedFreeQuestions[q.id]) {
            els.freeFeedbackBox.classList.add("hidden");
            return;
        }
        var key = findAnswerKey(q.id);
        var isCorrect = evaluateFreeQuestion(q);
        els.freeFeedbackBox.className = "feedback-box " + (isCorrect ? "is-correct" : "is-wrong");
        els.freeFeedbackTitle.textContent = isCorrect ? "Верно" : "Есть ошибка";

        var correctText = formatCorrectAnswerText(q, key);
        if (!isCorrect && correctText) {
            els.freeFeedbackCorrect.textContent = "Правильный ответ: " + correctText;
            els.freeFeedbackCorrect.classList.remove("hidden");
        } else {
            els.freeFeedbackCorrect.classList.add("hidden");
        }

        if (key && key.explanation) {
            els.freeFeedbackExplanation.textContent = "Пояснение: " + key.explanation;
            els.freeFeedbackExplanation.classList.remove("hidden");
        } else {
            els.freeFeedbackExplanation.classList.add("hidden");
        }
    }

    function openConfirmFinish() {
        var total = state.payload.questions.length;
        var answered = countAnsweredQuestions();
        var missing = total - answered;
        els.confirmMessage.textContent = missing > 0
            ? "Вы ответили на " + answered + " из " + total + " вопросов. Неотвеченные вопросы будут засчитаны как неверные."
            : "Вы ответили на все вопросы (" + total + "). Отправить ответы преподавателю?";
        els.confirmModal.classList.remove("hidden");
    }

    function buildSubmitRequest() {
        var answerList = state.payload.questions.map(function (q) {
            var a = state.answers[q.id] || {};
            return {
                questionId: q.id,
                selectedOptionIds: a.selectedOptionIds || [],
                orderedOptionIds: a.orderedOptionIds || [],
                matchedPairs: a.matchedPairs || {},
                textAnswer: a.textAnswer != null ? a.textAnswer : null
            };
        });
        return {
            sessionId: state.session.sessionId,
            attemptId: state.session.attemptId,
            answers: answerList,
            violations: state.violations.slice(),
            submittedAt: Date.now(),
            attemptToken: state.session.attemptToken
        };
    }

    async function submitCurrentAttempt(forceReason) {
        if (state.isSubmitting || !state.session || !state.payload) return;
        state.isSubmitting = true;
        els.confirmModal.classList.add("hidden");
        stopTimer();

        var requestPayload = buildSubmitRequest();
        state.lastSubmittedPayload = {
            attemptToken: state.session.attemptToken,
            session: state.session,
            payload: state.payload,
            answers: state.answers,
            request: requestPayload,
            forceReason: forceReason || null
        };

        // Сохраняем ответы локально до подтверждённой доставки преподавателю
        safeWriteJson(STORAGE_PENDING_SUBMIT, {
            attemptToken: state.session.attemptToken,
            studentName: state.session.studentName,
            studentGroup: state.session.studentGroup,
            request: requestPayload
        });

        try {
            var result = await apiSubmitAttempt(state.session.attemptToken, requestPayload);
            handleSubmitSuccess(result);
        } catch (err) {
            state.isFinished = true;
            applyExamProtection(false);
            disconnectWebSocket();
            showOfflineResultScreen(err.message);
        } finally {
            state.isSubmitting = false;
        }
    }

    function handleSubmitSuccess(result) {
        state.isFinished = true;
        state.lastResult = result;
        applyExamProtection(false);
        disconnectWebSocket();
        clearDraftState();
        safeWriteJson(STORAGE_PENDING_SUBMIT, null);
        syncPendingBanner();

        els.resultOfflineCard.classList.add("hidden");
        els.resultSummaryCard.classList.remove("hidden");

        els.resultStatusBadge.textContent = result.passed ? "Зачёт" : "Не сдан";
        els.resultStatusBadge.className = "badge " + (result.passed ? "badge-success" : "badge-error");

        els.resultManualBadge.classList.toggle("hidden", !result.hasManualReviewItems);
        els.resultManualHint.classList.toggle("hidden", !result.hasManualReviewItems);

        els.resultGradeBox.textContent = String(result.grade);
        els.resultGradeBox.className = "result-grade-circle" + (result.passed ? "" : " is-fail");

        els.resultScoreLine.textContent = result.earnedPoints + " из " + result.maxPoints + " баллов";
        els.resultPercentLine.textContent = result.percentage + "%";

        if (state.session) {
            els.resultStudentMeta.textContent = state.session.studentName + ", группа " + state.session.studentGroup;
        }

        renderResultReview(result);
        showView("result");
    }

    function showOfflineResultScreen(errorMessage) {
        els.resultSummaryCard.classList.add("hidden");
        els.resultReviewSection.classList.add("hidden");
        els.resultOfflineCard.classList.remove("hidden");
        if (errorMessage) {
            els.resultRetryError.textContent = errorMessage;
            els.resultRetryError.classList.remove("hidden");
        } else {
            els.resultRetryError.classList.add("hidden");
        }
        showView("result");
    }

    function formatStudentAnswerSummary(q, ans) {
        if (!ans) return "Нет ответа";
        if (q.type === "SINGLE_CHOICE" || q.type === "MULTIPLE_CHOICE") {
            if (!ans.selectedOptionIds.length) return "Нет ответа";
            var map = {};
            q.options.forEach(function (o) { map[o.id] = o.text; });
            return ans.selectedOptionIds.map(function (id) { return map[id] || id; }).join(", ");
        }
        if (q.type === "TEXT_INPUT" || q.type === "NUMBER_INPUT") {
            return (ans.textAnswer && ans.textAnswer.trim()) ? ans.textAnswer.trim() : "Нет ответа";
        }
        if (q.type === "ORDERING") {
            var oMap = {};
            q.options.forEach(function (o) { oMap[o.id] = o.text; });
            return ans.orderedOptionIds.map(function (id, idx) { return (idx + 1) + ". " + (oMap[id] || id); }).join("; ");
        }
        if (q.type === "MATCHING") {
            var rMap = {};
            q.matchingRight.forEach(function (r) { rMap[r.id] = r.text; });
            return q.matchingLeft.map(function (l) {
                var rId = ans.matchedPairs[l.id];
                return l.text + " -> " + (rId ? (rMap[rId] || rId) : "—");
            }).join("; ");
        }
        return "Нет ответа";
    }

    function renderResultReview(result) {
        if (!state.payload || state.payload.mode !== "FREE" || !Array.isArray(state.payload.answerKeys)) {
            els.resultReviewSection.classList.add("hidden");
            return;
        }
        els.resultReviewList.innerHTML = "";
        var outcomeMap = {};
        (result.questionOutcomes || []).forEach(function (o) {
            outcomeMap[o.questionId] = o;
        });

        state.payload.questions.forEach(function (q, idx) {
            var outcome = outcomeMap[q.id];
            var key = findAnswerKey(q.id);
            var ans = state.answers[q.id];

            var item = document.createElement("div");
            item.className = "review-item";

            var header = document.createElement("div");
            header.className = "review-item-header";

            var num = document.createElement("strong");
            num.textContent = "Вопрос " + (idx + 1);

            var badge = document.createElement("span");
            var ok = outcome ? outcome.isCorrect : false;
            badge.className = "badge " + (ok ? "badge-success" : "badge-error");
            badge.textContent = ok ? "Верно" : "Ошибка";

            header.appendChild(num);
            header.appendChild(badge);
            item.appendChild(header);

            var qText = document.createElement("div");
            qText.className = "review-item-question";
            qText.textContent = q.text;
            item.appendChild(qText);

            var yourAns = document.createElement("div");
            yourAns.className = "review-item-line";
            yourAns.textContent = "Ваш ответ: " + formatStudentAnswerSummary(q, ans);
            item.appendChild(yourAns);

            if (!ok && key) {
                var corrAns = document.createElement("div");
                corrAns.className = "review-item-line";
                corrAns.textContent = "Правильный ответ: " + formatCorrectAnswerText(q, key);
                item.appendChild(corrAns);
            }

            if (key && key.explanation) {
                var exp = document.createElement("div");
                exp.className = "review-item-line";
                exp.textContent = "Пояснение: " + key.explanation;
                item.appendChild(exp);
            }

            els.resultReviewList.appendChild(item);
        });

        els.resultReviewSection.classList.remove("hidden");
    }

    async function retryPendingSubmission() {
        var pending = safeReadJson(STORAGE_PENDING_SUBMIT);
        if (!pending || !pending.request || !pending.attemptToken) return;
        els.btnRetrySubmit.disabled = true;
        els.btnRetryPendingGlobal.disabled = true;
        try {
            var result = await apiSubmitAttempt(pending.attemptToken, pending.request);
            if (!state.session) {
                state.session = {
                    studentName: pending.studentName || "",
                    studentGroup: pending.studentGroup || ""
                };
            }
            handleSubmitSuccess(result);
        } catch (err) {
            els.resultRetryError.textContent = err.message || "Попытка отправки не удалась";
            els.resultRetryError.classList.remove("hidden");
            if (els.viewResult.classList.contains("hidden")) {
                showJoinError(err.message);
            }
        } finally {
            els.btnRetrySubmit.disabled = false;
            els.btnRetryPendingGlobal.disabled = false;
        }
    }

    async function handleJoinSubmit(event) {
        event.preventDefault();
        showJoinError("");

        var name = els.inputName.value.trim();
        var group = els.inputGroup.value.trim();
        var pin = els.inputPin.value.trim();

        if (!name) {
            showJoinError("Укажите фамилию и имя");
            els.inputName.focus();
            return;
        }
        if (!group) {
            showJoinError("Укажите номер группы");
            els.inputGroup.focus();
            return;
        }
        if (!pin) {
            showJoinError("Введите код доступа");
            els.inputPin.focus();
            return;
        }

        els.btnJoin.disabled = true;
        try {
            var savedDraft = safeReadJson(STORAGE_ACTIVE_SESSION);
            var existingToken = (savedDraft && savedDraft.session) ? savedDraft.session.attemptToken : null;
            var joinData = await apiJoinSession(name, group, pin, existingToken);
            var testPayload = await apiFetchTest(joinData.attemptToken);

            var sessionInfo = {
                sessionId: joinData.sessionId,
                attemptId: joinData.attemptId,
                attemptToken: joinData.attemptToken,
                studentName: name,
                studentGroup: group,
                pinCode: pin
            };

            var canRestore = savedDraft && savedDraft.session && savedDraft.session.attemptId === joinData.attemptId;
            startSessionRunner(sessionInfo, testPayload, canRestore ? savedDraft : null);
        } catch (err) {
            showJoinError(err.message || "Ошибка подключения");
        } finally {
            els.btnJoin.disabled = false;
        }
    }

    function resetToJoin() {
        clearDraftState();
        state.session = null;
        state.payload = null;
        state.answers = {};
        state.violations = [];
        state.isFinished = false;
        applyExamProtection(false);
        els.headerTitle.textContent = "Тестирование в аудитории";
        showView("join");
        syncPendingBanner();
    }

    function initEventListeners() {
        els.joinForm.addEventListener("submit", handleJoinSubmit);
        els.btnRetryPendingGlobal.addEventListener("click", retryPendingSubmission);
        els.btnRetrySubmit.addEventListener("click", retryPendingSubmission);

        els.btnPrev.addEventListener("click", function () {
            if (state.currentIndex > 0) {
                state.currentIndex--;
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                renderCurrentQuestion();
                persistDraftState();
                sendProgressUpdate();
            }
        });

        els.btnNext.addEventListener("click", function () {
            if (!state.payload) return;
            if (state.currentIndex < state.payload.questions.length - 1) {
                state.currentIndex++;
                state.freeWarning = null;
                state.emptyCheckCount = 0;
                renderCurrentQuestion();
                persistDraftState();
                sendProgressUpdate();
            } else {
                openConfirmFinish();
            }
        });

        els.btnFinishEarly.addEventListener("click", openConfirmFinish);
        els.btnConfirmCancel.addEventListener("click", function () {
            els.confirmModal.classList.add("hidden");
        });
        els.btnConfirmSubmit.addEventListener("click", function () {
            submitCurrentAttempt(null);
        });

        els.btnCheckFree.addEventListener("click", function () {
            if (!state.payload) return;
            var q = state.payload.questions[state.currentIndex];
            if (!isQuestionAnswered(q)) {
                state.emptyCheckCount++;
                if (state.emptyCheckCount >= 3) {
                    state.freeWarning = "EASTER_EGG";
                    els.warningModalText.textContent = "Пошёл нахуй, крестьянин кривозубый";
                    els.warningModal.classList.remove("hidden");
                } else {
                    state.freeWarning = "ANSWER_FIRST";
                }
                renderFreeFeedback(q);
                return;
            }
            state.emptyCheckCount = 0;
            state.freeWarning = null;
            state.checkedFreeQuestions[q.id] = true;
            renderFreeFeedback(q);
        });

        els.btnWarningOk.addEventListener("click", function () {
            els.warningModal.classList.add("hidden");
        });
        els.warningModal.addEventListener("click", function (e) {
            if (e.target === els.warningModal) {
                els.warningModal.classList.add("hidden");
            }
        });

        els.btnDone.addEventListener("click", resetToJoin);

        els.questionMediaImg.addEventListener("click", function () {
            els.imageModal.classList.remove("hidden");
        });
        els.btnZoomImage.addEventListener("click", function () {
            els.imageModal.classList.remove("hidden");
        });
        els.btnCloseImageModal.addEventListener("click", function () {
            els.imageModal.classList.add("hidden");
        });
        els.imageModal.addEventListener("click", function (e) {
            if (e.target === els.imageModal) {
                els.imageModal.classList.add("hidden");
            }
        });

        // Античит режима EXAM: сворачивание, смена вкладки, потеря фокуса, запрет копирования
        document.addEventListener("visibilitychange", function () {
            if (document.hidden) {
                recordViolation("TAB_SWITCHED");
            } else if (isExamActive()) {
                requestScreenWakeLock();
            }
        });

        window.addEventListener("blur", function () {
            recordViolation("FOCUS_LOST");
        });

        window.addEventListener("pagehide", function () {
            recordViolation("TAB_SWITCHED");
        });

        ["copy", "cut", "contextmenu"].forEach(function (evtName) {
            document.addEventListener(evtName, function (e) {
                if (!isExamActive()) return;
                var tag = e.target && e.target.tagName ? e.target.tagName.toUpperCase() : "";
                if (evtName !== "contextmenu" && (tag === "INPUT" || tag === "TEXTAREA")) return;
                e.preventDefault();
            });
        });

        window.addEventListener("online", function () {
            if (safeReadJson(STORAGE_PENDING_SUBMIT) && !els.viewResult.classList.contains("hidden")) {
                retryPendingSubmission();
            }
        });
    }

    async function bootstrap() {
        initEventListeners();
        syncPendingBanner();

        var params = new URLSearchParams(window.location.search);
        var urlPin = params.get("pin");
        if (urlPin) {
            els.inputPin.value = urlPin.trim();
        }

        // Автовосстановление прерванной попытки при перезагрузке страницы
        var draft = safeReadJson(STORAGE_ACTIVE_SESSION);
        if (draft && draft.session && draft.session.attemptToken) {
            els.inputName.value = draft.session.studentName || "";
            els.inputGroup.value = draft.session.studentGroup || "";
            if (!els.inputPin.value && draft.session.pinCode) {
                els.inputPin.value = draft.session.pinCode;
            }
            try {
                var rejoined = await apiJoinSession(
                    draft.session.studentName,
                    draft.session.studentGroup,
                    draft.session.pinCode,
                    draft.session.attemptToken
                );
                var payload = await apiFetchTest(rejoined.attemptToken);
                draft.session.attemptToken = rejoined.attemptToken;
                startSessionRunner(draft.session, payload, draft);
                return;
            } catch (e) {
                // Если сессия уже завершена преподавателем, чистим устаревший черновик
                clearDraftState();
            }
        }

        showView("join");
    }

    bootstrap();
})();
