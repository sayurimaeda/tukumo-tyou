(() => {
    const sidebar = document.querySelector(".app-sidebar");
    const settingsCard = document.getElementById("notice-settings");
    const schedule = document.getElementById("notice-schedule");
    const noticeView = document.querySelector("[data-latest-notice]");
    const message = document.getElementById("notification-message");
    const preferencesKey = "tsukumo-notice-preferences";
    const pendingKey = "tsukumo-notice-preferences-pending";
    const kinds = ["morning", "evening"];
    const defaults = { morning: { enabled: true, time: "07:00" }, evening: { enabled: true, time: "16:30" } };
    const isTime = value => typeof value === "string" && /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(value);
    function readJson(storage, key) {
        try { return JSON.parse(storage.getItem(key)); } catch { return null; }
    }
    function validPreferences(value) {
        return kinds.every(kind => typeof value?.[kind]?.enabled === "boolean" && isTime(value[kind].time));
    }
    function loadPreferences() {
        const saved = readJson(window.localStorage, preferencesKey);
        if (validPreferences(saved)) return saved;
        if (localStorage.getItem("tsukumo-notifications") === "disabled") {
            return { morning: { enabled: false, time: "07:00" }, evening: { enabled: false, time: "16:30" } };
        }
        return defaults;
    }

    if (settingsCard) {
        const pending = readJson(sessionStorage, pendingKey);
        sessionStorage.removeItem(pendingKey);
        if (settingsCard.dataset.settingsSaved === "true" && validPreferences(pending)) {
            try { localStorage.setItem(preferencesKey, JSON.stringify(pending)); }
            catch {
                const feedback = document.getElementById("notice-settings-message");
                feedback.textContent = "このブラウザーにお触れの設定を保存できませんでした。";
                feedback.hidden = false;
            }
        }
        const saved = loadPreferences();
        const controls = Object.fromEntries(kinds.map(kind => [kind, {
            enabled: document.getElementById(`${kind}-notice-enabled`),
            time: document.getElementById(`${kind}-notice-time`)
        }]));
        for (const kind of kinds) {
            const { enabled, time } = controls[kind];
            enabled.checked = (pending ?? saved)[kind]?.enabled ?? saved[kind].enabled;
            time.value = (pending ?? saved)[kind]?.time ?? saved[kind].time;
            time.disabled = !enabled.checked;
            enabled.addEventListener("change", () => { time.disabled = !enabled.checked; });
        }
        settingsCard.closest("form").addEventListener("submit", event => {
            const next = {};
            for (const kind of kinds) {
                const {enabled, time} = controls[kind];
                const value = isTime(time.value) ? time.value : saved[kind].time;
                if (enabled.checked && !isTime(time.value)) {
                    event.preventDefault();
                    time.reportValidity();
                    return;
                }
                next[kind] = { enabled: enabled.checked, time: value };
            }
            try { sessionStorage.setItem(pendingKey, JSON.stringify(next)); }
            catch {
                event.preventDefault();
                const feedback = document.getElementById("notice-settings-message");
                feedback.textContent = "このブラウザーにお触れの設定を保存できませんでした。";
                feedback.hidden = false;
            }
        });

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

    let latestNotice = "";
    function publishMessage(text) {
        if (!noticeView) return;
        noticeView.hidden = false;
        message.textContent = text;
    }
    const read = document.getElementById("notification-read");
    const stop = document.getElementById("notification-read-stop");
    read?.addEventListener("click", () => {
        if (latestNotice) JapaneseSpeech.play(latestNotice, publishMessage);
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
        const weekdaysWork = (Number(sidebar.dataset.workdays) & (1 << weekday)) !== 0;
        let holiday = false;
        if (sidebar.dataset.holidaysOff === "true" && weekdaysWork) {
            try {
                const response = await fetch(`/api/holidays?from=${today}&to=${today}`);
                holiday = Object.hasOwn(await response.json(), today);
            } catch { /* Retain weekday behavior if the holiday service is unavailable. */ }
        }
        const working = weekdaysWork && !holiday;
        const explicitToday = todo => todo.scheduledDate === today || todo.dueDate === today;
        const overdue = todo => Boolean(todo.dueDate && todo.dueDate < today && todo.progressStatus !== "COMPLETED");
        const relevant = kind === "morning"
            ? todos.filter(todo => (todo.daily && working) || explicitToday(todo))
            : todos.filter(todo => todo.progressStatus !== "COMPLETED" &&
                (!todo.daily || working || explicitToday(todo) || overdue(todo)));
        const names = relevant.slice(0, 5).map(todo => todo.taskName).join("、");
        if (kind === "morning") {
            latestNotice = `本日のお務めは${relevant.length}件です。${names}`;
        } else {
            latestNotice = `未完了のお務めは${relevant.length}件です。`;
            if (sidebar.dataset.twoStep !== "true") {
                const inProgress = relevant.filter(todo => todo.progressStatus === "IN_PROGRESS").length;
                latestNotice += `進行中が${inProgress}件、未着手が${relevant.length - inProgress}件です。`;
            }
            latestNotice += `期限超過は${relevant.filter(overdue).length}件です。${names}`;
        }
        publishMessage(latestNotice);
        if (read) read.hidden = false;
        if (stop) stop.hidden = false;
        if ("Notification" in window && Notification.permission === "granted") {
            // Some mobile browsers do not construct notifications in a page.
            try { new Notification("つくも帖", { body: latestNotice }); } catch { /* In-page notice remains available. */ }
        }
    }

    async function checkNotices() {
        const preferences = loadPreferences();
        updateSchedule(preferences);
        const now = tokyoNow();
        for (const kind of kinds) {
            if (!preferences[kind].enabled || preferences[kind].time !== now.time) continue;
            const key = `tsukumo-notice-${now.date}-${kind}`;
            const legacyKey = `tsukumo-notice-${now.date}-${defaults[kind].time}`;
            const deliver = async () => {
                if (localStorage.getItem(key) || localStorage.getItem(legacyKey)) return;
                localStorage.setItem(key, "sent");
                try { await sendDailyNotice(kind, now.date); }
                catch { publishMessage("お務めを取得できず、お触れを作成できませんでした。"); }
            };
            if (navigator.locks) await navigator.locks.request(key, deliver);
            else await deliver();
        }
    }
    window.addEventListener("storage", event => {
        if (event.key === preferencesKey) updateSchedule(loadPreferences());
    });
    checkNotices();
    window.setInterval(checkNotices, 20000);
})();
