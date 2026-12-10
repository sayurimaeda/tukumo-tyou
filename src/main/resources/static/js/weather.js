const WeatherReport = (() => {
    const byId = id => document.getElementById(id);
    const dateFormat = new Intl.DateTimeFormat("ja-JP", {
        timeZone: "Asia/Tokyo", month: "numeric", day: "numeric", weekday: "short"
    });
    const clockFormat = new Intl.DateTimeFormat("ja-JP", {
        timeZone: "Asia/Tokyo", year: "numeric", month: "numeric", day: "numeric",
        hour: "2-digit", minute: "2-digit"
    });
    const tokyoDate = new Intl.DateTimeFormat("sv-SE", {
        timeZone: "Asia/Tokyo", year: "numeric", month: "2-digit", day: "2-digit"
    });
    const unavailable = "現在、空模様を取得できません。";
    const statusText = {
        disabled: "空模様の表示は無効です。",
        unconfigured: "現場の地域を設定してください。",
        unavailable
    };
    const choice = () => SharedState.get().preferences.weather;
    const todayKey = () => tokyoDate.format(new Date());
    const siteKey = settings => JSON.stringify([todayKey(), settings?.site]);
    let pending;

    async function load() {
        const settings = choice();
        if (byId("portfolio-notice-preview") || !settings?.enabled) return {status: "disabled"};
        if (!settings.site) return {status: "unconfigured"};
        const key = siteKey(settings);
        if (pending?.key === key) return pending.request;
        const request = (async () => {
            try {
                const response = await fetch("/api/weather", {cache: "no-store", signal: AbortSignal.timeout(6500)});
                if (!response.ok) return {status: "unavailable"};
                const result = await response.json();
                return siteKey(choice()) === key && choice()?.enabled ? result : {status: "unavailable"};
            } catch {
                return {status: "unavailable"};
            }
        })().finally(() => { if (pending?.request === request) pending = undefined; });
        pending = {key, request};
        return request;
    }

    function labelled(label, value, unit) {
        return Number.isFinite(value) ? label + value + unit : null;
    }

    function dayText(day, includeWind) {
        if (!day) return "予報なし";
        return [
            day.weather ? [day.icon, day.weather].filter(Boolean).join(" ") : null,
            labelled("最高 ", day.high, "℃"), labelled("最低 ", day.low, "℃"),
            labelled("最大降水確率 ", day.rain, "%"),
            includeWind ? labelled("最大風速 ", day.wind, "m/s") : null
        ].filter(Boolean).join(" / ");
    }

    function today(report, date = todayKey()) {
        const day = report?.forecast?.days.find(item => item.date === date);
        return day ? {region: report.region, day, humidity: report.forecast.current?.humidity ?? null} : null;
    }

    let readRequest = 0;
    async function play(weekly, reportMessage) {
        const request = ++readRequest;
        const data = await load();
        if (request !== readRequest) return;
        const snapshot = today(data);
        const facts = {
            weather: snapshot,
            days: data.forecast?.days ?? [],
            region: data.region,
            status: data.status,
            today: todayKey()
        };
        const context = weekly ? "weather-week" : "weather";
        const state = SharedState.get();
        reportMessage(SpeechText.render(facts, context, state.companionCode, state.preferences.voice.toneMode));
        JapaneseSpeech.play(facts, reportMessage, {context});
    }

    function stop() {
        readRequest++;
        JapaneseSpeech.stop();
    }

    let viewRevision = 0;

    async function showHome(revision, changed) {
        const card = byId("weather-title")?.closest("section");
        if (!card) return;
        if (changed) {
            card.hidden = !choice()?.enabled;
            byId("weather-home-report").hidden = true;
            byId("weather-configure").hidden = true;
            byId("weather-home-message").textContent = card.hidden ? "" : "空模様を取得しています。";
        }
        const data = await load();
        if (revision !== viewRevision) return;
        card.hidden = data.status === "disabled";
        byId("weather-home-report").hidden = data.status !== "ready";
        byId("weather-configure").hidden = data.status !== "unconfigured";
        byId("weather-home-message").textContent = statusText[data.status] ?? "";
        if (data.status !== "ready") return;
        byId("weather-region").textContent = data.region;
        byId("weather-today").textContent = "本日の予報　" + dayText(today(data)?.day, true);
        byId("weather-fetched").textContent = "取得 " + clockFormat.format(new Date(data.forecast.fetchedAt)) + "（日本時間）";
        const now = data.forecast.current;
        const current = byId("weather-current");
        current.hidden = !now;
        if (now) {
            const values = [
                labelled("気温 ", now.temperature, "℃"), labelled("湿度 ", now.humidity, "%"),
                labelled("風速 ", now.wind, "m/s"),
                labelled(now.forecastHour?.slice(11, 16) + "の予報 降水確率 ", now.hourlyRain, "%")
            ].filter(Boolean);
            current.textContent = "現在の推定値 " + now.time.slice(11, 16) + "　" + (values.join(" / ") || "値なし");
        }
        byId("weather-days").replaceChildren(...data.forecast.days.map(day => {
            const row = document.createElement("li");
            row.textContent = dateFormat.format(new Date(day.date + "T00:00:00+09:00")) + "　" + dayText(day, false);
            return row;
        }));
    }

    async function showCalendar(revision) {
        const note = byId("calendar-weather-note");
        const calendar = note?.closest(".calendar");
        if (!calendar) return;
        calendar.querySelectorAll(".calendar-weather").forEach(item => item.remove());
        note.hidden = true;
        if (!choice()?.enabled || !choice().calendar) return;
        const current = todayKey();
        const finalDay = new Date(current + "T00:00:00+09:00");
        finalDay.setUTCDate(finalDay.getUTCDate() + 6);
        if (calendar.dataset.to < current || calendar.dataset.from > tokyoDate.format(finalDay)) return;
        const data = await load();
        if (revision !== viewRevision) return;
        note.hidden = data.status === "disabled";
        byId("calendar-weather-status").textContent = statusText[data.status] ?? ("空模様　" + data.region);
        if (data.status === "unconfigured") {
            const link = document.createElement("a");
            link.href = "/settings#weather-settings";
            link.textContent = " 現場の地域を設定する";
            byId("calendar-weather-status").append(link);
        }
        if (data.status !== "ready") return;
        const weekly = calendar.dataset.view === "week";
        const forecasts = new Map(data.forecast.days.map(day => [day.date, day]));
        for (const cell of calendar.querySelectorAll(".calendar-cell[data-date]")) {
            const day = forecasts.get(cell.dataset.date);
            if (!day || (!weekly && !day.icon)) continue;
            const item = document.createElement("span");
            item.className = "calendar-weather";
            item.textContent = weekly ? dayText(day, false) : day.icon;
            item.setAttribute("aria-label", "空模様 " + dayText(day, false));
            item.title = dayText(day, false);
            cell.append(item);
        }
    }

    const panel = byId("weather-settings");
    if (panel) {
        const form = panel.closest("form");
        const switches = Object.fromEntries(["enabled", "calendar", "morning"].map(key => [key, byId("weather-" + key)]));
        const results = byId("weather-results");
        const input = byId("weather-location");
        const search = byId("weather-search");
        const clear = byId("weather-clear");
        const message = byId("weather-settings-message");
        const draft = SharedState.draft.weather;
        let sites = [];
        function showSettings() {
            for (const [key, input] of Object.entries(switches)) input.checked = draft[key];
            byId("weather-selected").textContent = draft.site ? "選んだ地域　" + draft.site.name : "地域は未設定です。";
            clear.hidden = !draft.site;
        }
        for (const [key, input] of Object.entries(switches)) {
            input.addEventListener("change", () => { draft[key] = input.checked; });
        }
        results.addEventListener("change", () => {
            if (results.value === "") return;
            draft.site = sites[Number(results.value)];
            showSettings();
        });
        clear.addEventListener("click", () => {
            draft.site = null;
            results.value = "";
            showSettings();
            form.dispatchEvent(new Event("change", {bubbles: true}));
        });
        async function searchSites() {
            const q = input.value.trim();
            if (q.length < 2) {
                message.textContent = "市区町村名などを2文字以上入力してください。";
                return;
            }
            search.disabled = true;
            results.hidden = true;
            message.textContent = "地域を検索しています。";
            try {
                const response = await fetch("/api/weather/locations?" + new URLSearchParams({q}), {
                    cache: "no-store", signal: AbortSignal.timeout(9500)
                });
                if (!response.ok) throw new Error("Location lookup failed");
                sites = await response.json();
                results.replaceChildren(new Option("現場の地域を選ぶ", ""),
                    ...sites.map((site, index) => new Option(site.name, index)));
                results.hidden = !sites.length;
                message.textContent = sites.length ? "地域を選び、設定を保存してください。" : "候補が見つかりませんでした。";
            } catch {
                message.textContent = "現在、地域を検索できません。";
            } finally {
                search.disabled = false;
            }
        }
        search.addEventListener("click", searchSites);
        input.addEventListener("keydown", event => {
            if (event.key !== "Enter" || event.isComposing) return;
            event.preventDefault();
            if (!search.disabled) void searchSites();
        });
        showSettings();
    }

    byId("weather-read")?.addEventListener("click", () => {
        byId("weather-stop").hidden = false;
        void play(false, text => byId("weather-home-message").textContent = text);
    });
    byId("weather-stop")?.addEventListener("click", stop);
    if (byId("weather-title") || byId("calendar-weather-note")) {
        let refreshed = 0;
        let previousKey;
        function refreshViews() {
            if (document.hidden) return;
            const settings = choice();
            const key = JSON.stringify([siteKey(settings), settings?.enabled, settings?.calendar]);
            const changed = key !== previousKey;
            const now = Date.now();
            if (!changed && now - refreshed < 30 * 60 * 1000) return;
            previousKey = key;
            refreshed = now;
            const revision = ++viewRevision;
            if (changed) readRequest++;
            void showHome(revision, changed);
            void showCalendar(revision);
        }
        refreshViews();
        window.setInterval(refreshViews, 30 * 60 * 1000);
        document.addEventListener("visibilitychange", refreshViews);
        document.addEventListener("shared-state-change", refreshViews);
    }
    return { load, today, play, stop };
})();
