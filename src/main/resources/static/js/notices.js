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

    async function checkNotices() {
        let preferences = SharedState.get().preferences;
        updateSchedule(preferences);
        let now = tokyoNow();
        void saveHistory(now.date);
        if (!kinds.some(kind => preferences[kind].enabled && preferences[kind].time === now.time)) return;
        await SharedState.refresh({ reload: false });
        preferences = SharedState.get().preferences;
        now = tokyoNow();
        for (const kind of kinds) {
            if (!preferences[kind].enabled || preferences[kind].time !== now.time) continue;
            const key = SharedState.storageKey(`tsukumo-notice-${now.date}-${kind}`);
            const legacyKey = SharedState.storageKey(`tsukumo-notice-${now.date}-${defaults[kind].time}`);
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
    document.addEventListener("shared-state-change", () => {
        updateSchedule(SharedState.get().preferences);
    });
    checkNotices();
    window.setInterval(checkNotices, 20000);
})();
