(() => {
    const settingsCard = document.getElementById("notice-settings");
    const schedule = document.getElementById("notice-schedule");
    const noticeView = document.querySelector("[data-latest-notice]");
    const message = document.getElementById("notification-message");
    const kinds = ["morning", "evening"];
    const defaults = { morning: { time: "07:00" }, evening: { time: "16:30" } };
    const isTime = value => /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(value);

    if (settingsCard) {
        const draft = SharedState.draft;
        const controls = Object.fromEntries(kinds.map(kind => [kind, {
            enabled: document.getElementById(kind + "-notice-enabled"),
            time: document.getElementById(kind + "-notice-time")
        }]));
        function showDraft() {
            for (const kind of kinds) {
                const {enabled, time} = controls[kind];
                enabled.checked = draft[kind].enabled;
                time.value = draft[kind].time;
                time.disabled = !enabled.checked;
            }
        }
        for (const kind of kinds) {
            const {enabled, time} = controls[kind];
            enabled.addEventListener("change", () => {
                draft[kind].enabled = enabled.checked;
                if (!enabled.checked && !isTime(time.value)) time.value = draft[kind].time;
                time.disabled = !enabled.checked;
            });
            time.addEventListener("input", () => {
                if (isTime(time.value)) draft[kind].time = time.value;
            });
        }
        document.addEventListener("shared-preferences-draft", showDraft);
        showDraft();
        const permit = document.getElementById("notification-enable");
        const permissionState = document.getElementById("notice-permission-state");
        function reportPermission() {
            const available = "Notification" in window && window.isSecureContext;
            const state = available ? Notification.permission : "unsupported";
            permissionState.textContent = {
                granted: "許可済みです。通知時刻と有効・無効は上の設定で変更できます。",
                default: "未許可です。画面内のお触れは確認できます。",
                denied: "拒否されています。変更するにはブラウザーのサイト設定をご確認ください。",
                unsupported: "このブラウザーまたは接続ではブラウザー通知を利用できません。画面内のお触れは確認できます。"
            }[state];
            permit.disabled = state !== "default";
        }
        permit.addEventListener("click", async () => {
            permit.disabled = true;
            try { await Notification.requestPermission(); }
            catch {
                reportPermission();
                permissionState.textContent = "ブラウザーの通知許可を確認できませんでした。サイト設定をご確認ください。";
                return;
            }
            reportPermission();
        });
        window.addEventListener("focus", reportPermission);
        reportPermission();
    }

    function updateSchedule(preferences) {
        if (!schedule) return;
        const times = kinds.filter(kind => preferences[kind].enabled).map(kind => {
            const time = preferences[kind].time.replace(/^0/, "");
            return (kind === "morning" ? "朝" : "夕刻") + time;
        });
        schedule.textContent = times.length ? `${times.join("と")}に、お務めについてお知らせします。`
            : "朝夕のお触れは現在お休み中です。";
    }

    let latestFacts;
    let latestKind;
    const previewOnly = Boolean(document.getElementById("portfolio-notice-preview"));
    const pendingHistory = new Map();
    let savingHistory = false;

    async function saveHistory(today) {
        if (savingHistory || !pendingHistory.size) return;
        savingHistory = true;
        try {
            for (const [kind, notice] of pendingHistory) {
                if (notice.facts.today !== today) {
                    pendingHistory.delete(kind);
                    continue;
                }
                const response = await fetch("/api/notice-history", {
                    method: "POST", headers: SharedState.csrfHeaders({"Content-Type": "application/json"}), body: JSON.stringify(notice)
                });
                if (response.ok) {
                    pendingHistory.delete(kind);
                    document.dispatchEvent(new Event("notice-history-change"));
                } else {
                    if (response.status >= 400 && response.status < 500) pendingHistory.delete(kind);
                    document.dispatchEvent(new Event("notice-history-save-error"));
                }
            }
        } catch {
            document.dispatchEvent(new Event("notice-history-save-error"));
        } finally {
            savingHistory = false;
        }
    }

    function publishMessage(text) {
        if (!noticeView) return;
        noticeView.hidden = false;
        message.textContent = text;
    }
    const read = document.getElementById("notification-read");
    const stop = document.getElementById("notification-read-stop");
    read?.addEventListener("click", () => {
        if (latestFacts) JapaneseSpeech.play(latestFacts, publishMessage, { context: latestKind });
    });
    stop?.addEventListener("click", () => JapaneseSpeech.stop());

    const clock = new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Tokyo", year: "numeric", month: "2-digit", day: "2-digit",
        hour: "2-digit", minute: "2-digit", hourCycle: "h23"
    });
    function tokyoNow() {
        const parts = Object.fromEntries(clock.formatToParts(new Date()).map(part => [part.type, part.value]));
        return { date: `${parts.year}-${parts.month}-${parts.day}`, time: `${parts.hour}:${parts.minute}` };
    }

    async function sendDailyNotice(kind, today) {
        const response = await fetch("/api/todos");
        if (!response.ok) throw new Error("tasks unavailable");
        const todos = await response.json();
        const weekday = new Date(today + "T00:00:00Z").getUTCDay();
        const state = SharedState.get();
        const weekdaysWork = (state.workdayMask & (1 << weekday)) !== 0;
        let holiday = false;
        if (state.holidaysOff && weekdaysWork) {
            try {
                const response = await fetch(`/api/holidays?from=${today}&to=${today}`);
                holiday = Object.hasOwn(await response.json(), today);
            } catch { /* Retain weekday behavior if the holiday service is unavailable. */ }
        }
        const working = state.dayOverrides?.[today] ?? (weekdaysWork && !holiday);
        const explicitToday = todo => todo.scheduledDate === today || todo.dueDate === today || (todo.startsAt&&todo.endsAt&&todo.startsAt.slice(0,10)<=today&&Date.parse(todo.endsAt+'+09:00')>Date.parse(today+'T00:00:00+09:00'));
        const overdue = todo => Boolean(!todo.daily && todo.dueDate && todo.dueDate < today && todo.progressStatus !== "COMPLETED");
        const relevant = kind === "morning"
            ? todos.filter(todo => (todo.daily && working) || explicitToday(todo))
            : todos.filter(todo => todo.progressStatus !== "COMPLETED" &&
                (!todo.daily || working || explicitToday(todo)));
        const options=state.preferences.noticeOptions??{};
        const extraOn=options.tomorrow||options.near||options.overdue;
        const names = relevant.slice(0, extraOn?3:5).map(todo => todo.taskName).join("、");
        const facts = { today, total: relevant.length, twoStep: state.twoStep,
            inProgress: relevant.filter(task => task.progressStatus === "IN_PROGRESS").length,
            tasks: relevant.slice(0, 5), overdue: relevant.filter(overdue) };
        let content;
        if (kind === "morning") {
            content = `本日のお務めは${relevant.length}件です。${names}`;
            if (!previewOnly && state.preferences.weather?.morning) {
                const snapshot = WeatherReport.today(await WeatherReport.load(), today);
                if (snapshot) {
                    facts.weather = {region: snapshot.region, day: snapshot.day};
                    content += " " + SpeechText.render({weather: facts.weather}, "weather", null, "standard");
                }
            }
        } else {
            content = `未完了のお務めは${relevant.length}件です。`;
            if (!state.twoStep) {
                content += `進行中が${facts.inProgress}件、未着手が${relevant.length - facts.inProgress}件です。`;
            }
            content += `期限超過は${facts.overdue.length}件です。${names}`;
        }
        const plusDays=days=>{const date=new Date(today+'T00:00:00Z');date.setUTCDate(date.getUTCDate()+days);return date.toISOString().slice(0,10);};
        const tomorrow=plusDays(1),near=plusDays(options.days??3);
        const extras=[];
        const add=(enabled,label,filter)=>{if(enabled){const matches=todos.filter(t=>t.progressStatus!=='COMPLETED'&&filter(t));extras.push({label,count:matches.length,tasks:matches.slice(0,1)});}};
        // Daily tasks have no independent per-day completion history; include only explicit dated tasks here.
        add(options.tomorrow,'翌日のお務め',t=>!t.daily&&(t.scheduledDate===tomorrow||t.dueDate===tomorrow));
        add(options.near,'期限が近いお務め',t=>!t.daily&&t.dueDate&&t.dueDate>=today&&t.dueDate<=near);
        add(options.overdue,'期限超過のお務め',overdue);
        if(extras.length){facts.noticeExtras=extras;content+=' '+extras.map(e=>`${e.label}は${e.count}件です。${e.tasks.map(t=>t.taskName).join('、')}`).join(' ');}
        latestFacts = facts;
        latestKind = kind;
        const source = document.getElementById("notification-weather-source");
        if (source) source.hidden = !facts.weather;
        publishMessage(content);
        if (!previewOnly) {
            pendingHistory.set(kind, {kind, content, facts});
            void saveHistory(today);
        }
        if (read) read.hidden = false;
        if (stop) stop.hidden = false;
        if ("Notification" in window && Notification.permission === "granted") {
            // Some mobile browsers do not construct notifications in a page.
            try { new Notification("つくも帖", { body: content }); } catch { /* In-page notice remains available. */ }
        }
    }

    const DELIVERY_DB = "tsukumo-notice-delivery-v1";
    let deliveryDbPromise;
    function deliveryDb() {
        if (!window.indexedDB) return Promise.reject(new Error("cross-tab storage unavailable"));
        if (!deliveryDbPromise) deliveryDbPromise = new Promise((resolve, reject) => {
            const request = indexedDB.open(DELIVERY_DB, 1);
            request.onupgradeneeded = () => request.result.createObjectStore("deliveries", {keyPath: "key"});
            request.onsuccess = () => resolve(request.result);
            request.onerror = () => reject(request.error || new Error("delivery storage unavailable"));
        });
        return deliveryDbPromise;
    }
    function readDeliveryRecord(db, key, mutate) {
        return new Promise((resolve, reject) => {
            const tx = db.transaction("deliveries", "readwrite");
            const store = tx.objectStore("deliveries");
            const request = store.get(key);
            let value = false;
            request.onsuccess = () => { value = mutate(store, request.result); };
            tx.oncomplete = () => resolve(value);
            tx.onerror = () => reject(tx.error || new Error("delivery storage transaction failed"));
            tx.onabort = () => reject(tx.error || new Error("delivery storage transaction aborted"));
        });
    }
    const RETRY_DELAYS_MS = [60_000, 300_000, 900_000]; // 暫定値。正式な再試行間隔は未決定。
    const MAX_NOTICE_ATTEMPTS = RETRY_DELAYS_MS.length + 1;
    const LEASE_MS = 120_000;
    const ownerToken = crypto.randomUUID?.() || `${Date.now()}-${Math.random()}`;
    async function claimDelivery(key) {
        const db = await deliveryDb();
        return readDeliveryRecord(db, key, (store, old) => {
            const now = Date.now();
            if (old?.state === "sent" || old?.state === "exhausted") return false;
            if (old?.leaseUntil > now || old?.nextAttemptAt > now) return false;
            if ((old?.attempts || 0) >= MAX_NOTICE_ATTEMPTS) return false;
            store.put({key, owner: ownerToken, state: "sending", attempts: old?.attempts || 0,
                nextAttemptAt: 0, leaseUntil: now + LEASE_MS});
            return true;
        });
    }
    async function completeDelivery(key, succeeded) {
        const db = await deliveryDb();
        return readDeliveryRecord(db, key, (store, old) => {
            if (!old || old.owner !== ownerToken || old.state !== "sending") return false;
            if (succeeded) store.put({...old, state: "sent", leaseUntil: 0, nextAttemptAt: 0});
            else {
                const attempts = old.attempts + 1;
                const exhausted = attempts >= MAX_NOTICE_ATTEMPTS;
                const delay = RETRY_DELAYS_MS[Math.max(0, attempts - 1)];
                store.put({...old, state: exhausted ? "exhausted" : "retry", attempts,
                    leaseUntil: 0, nextAttemptAt: exhausted ? 0 : Date.now() + delay});
            }
            return true;
        });
    }
    async function retryIsDue(key) {
        const db = await deliveryDb();
        return new Promise((resolve, reject) => {
            const tx = db.transaction("deliveries", "readonly");
            const request = tx.objectStore("deliveries").get(key);
            let due = false;
            request.onsuccess = () => { due = request.result?.state === "retry" && request.result.nextAttemptAt <= Date.now(); };
            tx.oncomplete = () => resolve(due);
            tx.onerror = () => reject(tx.error || new Error("delivery retry lookup failed"));
            tx.onabort = () => reject(tx.error || new Error("delivery retry lookup aborted"));
        });
    }
    async function checkNotices() {
        let preferences = SharedState.get().preferences;
        updateSchedule(preferences);
        let now = tokyoNow();
        void saveHistory(now.date);
        let dueRetries = new Set();
        try {
            const checks = await Promise.all(kinds.filter(kind => preferences[kind].enabled).map(async kind => {
                const key = SharedState.storageKey(`tsukumo-notice-${now.date}-${kind}`);
                return await retryIsDue(key) ? kind : null;
            }));
            dueRetries = new Set(checks.filter(Boolean));
        } catch { /* The scheduled attempt below will report unavailable coordination storage. */ }
        if (!kinds.some(kind => preferences[kind].enabled && preferences[kind].time === now.time) && !dueRetries.size) return;
        await SharedState.refresh({ reload: false });
        preferences = SharedState.get().preferences;
        now = tokyoNow();
        for (const kind of kinds) {
            if (!preferences[kind].enabled) continue;
            const key = SharedState.storageKey(`tsukumo-notice-${now.date}-${kind}`);
            const scheduled = preferences[kind].time === now.time;
            const retryDue = dueRetries.has(kind) || await retryIsDue(key).catch(() => false);
            if (!scheduled && !retryDue) continue;
            const legacyKey = SharedState.storageKey(`tsukumo-notice-${now.date}-${defaults[kind].time}`);
            try { if (localStorage.getItem(key) || localStorage.getItem(legacyKey)) continue; }
            catch { /* IndexedDB remains the delivery source of truth. */ }
            const deliver = async () => {
                try {
                    if (!await claimDelivery(key)) return;
                } catch {
                    publishMessage("複数画面でのお触れ重複を防ぐ保存領域を利用できないため、今回は通知を保留しました。");
                    return;
                }
                try {
                    await sendDailyNotice(kind, now.date);
                    await completeDelivery(key, true);
                } catch {
                    await completeDelivery(key, false).catch(() => {});
                    publishMessage("お務めを取得できず、お触れを表示できませんでした。時間をおいて再試行します。");
                }
            };
            if (navigator.locks?.request) await navigator.locks.request(key, deliver);
            else await deliver(); // IndexedDB read/write transaction provides cross-tab exclusion.
        }
    }
    document.addEventListener("shared-state-change", () => {
        updateSchedule(SharedState.get().preferences);
    });
    checkNotices();
    window.setInterval(checkNotices, 20000);
})();
