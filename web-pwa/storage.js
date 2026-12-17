(function (root) {
    "use strict";

    const DB_NAME = "susmu_home_tests_v1";
    const DB_VERSION = 1;
    const STORE_TESTS = "tests";
    const STORE_ATTEMPTS = "attempts";

    function openDb() {
        return new Promise((resolve, reject) => {
            if (!("indexedDB" in root)) {
                reject(new Error("Локальное хранилище недоступно в этом браузере"));
                return;
            }
            const req = indexedDB.open(DB_NAME, DB_VERSION);
            req.onupgradeneeded = () => {
                const db = req.result;
                if (!db.objectStoreNames.contains(STORE_TESTS)) {
                    const testsStore = db.createObjectStore(STORE_TESTS, { keyPath: "id" });
                    testsStore.createIndex("importedAt", "importedAt", { unique: false });
                }
                if (!db.objectStoreNames.contains(STORE_ATTEMPTS)) {
                    const attemptsStore = db.createObjectStore(STORE_ATTEMPTS, { keyPath: "id" });
                    attemptsStore.createIndex("testId", "testId", { unique: false });
                    attemptsStore.createIndex("finishedAt", "finishedAt", { unique: false });
                }
            };
            req.onsuccess = () => resolve(req.result);
            req.onerror = () => reject(req.error || new Error("Ошибка открытия хранилища"));
        });
    }

    function runTx(storeName, mode, fn) {
        return openDb().then((db) => new Promise((resolve, reject) => {
            const tx = db.transaction(storeName, mode);
            const store = tx.objectStore(storeName);
            const request = fn(store);
            let resultValue;
            if (request && typeof request.onsuccess !== "undefined") {
                request.onsuccess = () => {
                    resultValue = request.result;
                };
            }
            tx.oncomplete = () => {
                db.close();
                resolve(resultValue);
            };
            tx.onerror = () => {
                db.close();
                reject(tx.error || new Error("Ошибка записи данных"));
            };
        }));
    }

    const storageApi = {
        saveTest(record) {
            return runTx(STORE_TESTS, "readwrite", (store) => store.put(record));
        },

        getAllTests() {
            return runTx(STORE_TESTS, "readonly", (store) => store.getAll()).then((list) =>
                (list || []).sort((a, b) => (b.importedAt || 0) - (a.importedAt || 0))
            );
        },

        getTestById(id) {
            return runTx(STORE_TESTS, "readonly", (store) => store.get(id));
        },

        deleteTest(id) {
            return runTx(STORE_TESTS, "readwrite", (store) => store.delete(id));
        },

        saveAttempt(attempt) {
            return runTx(STORE_ATTEMPTS, "readwrite", (store) => store.put(attempt));
        },

        getAllAttempts() {
            return runTx(STORE_ATTEMPTS, "readonly", (store) => store.getAll()).then((list) =>
                (list || []).sort((a, b) => (b.finishedAt || 0) - (a.finishedAt || 0))
            );
        },

        deleteAttempt(id) {
            return runTx(STORE_ATTEMPTS, "readwrite", (store) => store.delete(id));
        }
    };

    root.SusmuPwaStorage = storageApi;
})(typeof window !== "undefined" ? window : globalThis);
