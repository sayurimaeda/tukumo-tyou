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
    document.addEventListener("calendar-grid-updated", () => {
        const revision = ++viewRevision;
        void showCalendar(revision);
    });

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
        const weekly = calendar.dataset.view === "week" || calendar.dataset.view === "time-week";
        const forecasts = new Map(data.forecast.days.map(day => [day.date, day]));
        const forecastCells = calendar.dataset.timeGrid === "true"
            ? calendar.querySelectorAll(".time-grid-day[data-date]")
            : calendar.querySelectorAll(".calendar-cell[data-date]");
        for (const cell of forecastCells) {
            const day = forecasts.get(cell.dataset.date);
            if (!day) continue;
            const item = document.createElement("span");
            item.className = "calendar-weather";
            const icon = document.createElement("span");
            icon.className = "calendar-weather-icon";
            icon.textContent = day.icon || "";
            item.append(icon);
            const description = document.createElement("span");
            description.className = "calendar-weather-name";
            description.textContent = day.weather || "予報情報なし";
            item.append(description);
            const temperatures = document.createElement("span");
            temperatures.className = "calendar-weather-temperatures";
            temperatures.textContent = `最高 ${Number.isFinite(day.high) ? day.high + "℃" : "—"}　最低 ${Number.isFinite(day.low) ? day.low + "℃" : "—"}`;
            item.append(temperatures);
            const rain = document.createElement("span");
            rain.className = "calendar-weather-rain";
            rain.textContent = `降水 ${Number.isFinite(day.rain) ? day.rain + "%" : "—"}`;
            item.append(rain);
            item.setAttribute("aria-label", "空模様 " + dayText(day, false));
            item.title = dayText(day, false);
            cell.append(item);
        }
    }

    // One independent search per field. Neither typing nor receiving results commits a region.
    function regionPicker(input, search, results, message, choose) {
        let version = 0, timer, request, composing = false, lastStart = 0;
        function reset() {
            version++;
            clearTimeout(timer);
            request?.abort();
            request = null;
            results.replaceChildren();
            results.hidden = true;
            message.textContent = "";
        }
        function schedule(manual) {
            if (composing || (manual && request)) return;
            reset();
            const q = input.value.trim();
            if (Array.from(q).length < 2 || q.length > 60) {
                if (q || manual) message.textContent = "市区町村名などを2〜60文字で入力してください。";
                return;
            }
            const ticket = version;
            timer = setTimeout(async () => {
                lastStart = Date.now();
                const controller = request = new AbortController();
                const timeout = setTimeout(() => controller.abort(), 9500);
                message.textContent = "地域を検索しています。";
                try {
                    const response = await fetch("/api/weather/locations?" + new URLSearchParams({q}), {
                        cache: "no-store", signal: controller.signal
                    });
                    if (!response.ok) throw new Error();
                    const places = await response.json();
                    if (version !== ticket) return;
                    if (!Array.isArray(places) || places.some(p => !p?.name ||
                            !Number.isFinite(p.latitude) || !Number.isFinite(p.longitude))) throw new Error();
                    message.textContent = places.length ? places.length + "件の候補から地域を選んでください。" : "候補が見つかりませんでした。";
                    for (const place of places) {
                        const button = document.createElement("button");
                        button.type = "button";
                        button.className = "btn sub";
                        button.textContent = place.name;
                        button.addEventListener("click", () => {
                            if (ticket !== version) return;
                            reset();
                            input.value = place.name;
                            choose(place);
                            input.focus();
                        });
                        results.append(button);
                    }
                    results.hidden = !places.length;
                } catch {
                    if (version === ticket) message.textContent = "地域を検索できませんでした。通信状態を確認し、時間をおいて再度お試しください。";
                } finally {
                    clearTimeout(timeout);
                    if (version === ticket) request = null;
                }
            }, Math.max(manual ? 0 : 450, 800 - (Date.now() - lastStart)));
        }
        input.addEventListener("compositionstart", () => { composing = true; reset(); });
        input.addEventListener("compositionend", () => { composing = false; schedule(false); });
        input.addEventListener("input", event => {
            if (!composing && !event.isComposing) schedule(false);
        });
        search.addEventListener("click", () => schedule(true));
        input.addEventListener("keydown", event => {
            if (composing || event.isComposing || event.keyCode === 229) return;
            if (event.key === "Enter") {
                event.preventDefault();
                schedule(true);
            } else if (event.key === "ArrowDown" && results.firstElementChild) {
                event.preventDefault();
                results.firstElementChild.focus();
            } else if (event.key === "Escape") reset();
        });
        results.addEventListener("keydown", event => {
            if (event.key === "Escape") { reset(); input.focus(); }
            if (!["ArrowUp", "ArrowDown"].includes(event.key)) return;
            event.preventDefault();
            if (event.key === "ArrowUp") (event.target.previousElementSibling || input).focus();
            else event.target.nextElementSibling?.focus();
        });
        return reset;
    }

    for (const field of document.querySelectorAll(".region-field")) {
        const input = field.querySelector('input[name="region"]');
        input.autocomplete = "off";
        const saved = input.defaultValue;
        let chosen = saved;
        function describe() {
            const needsChoice = input.value !== "" && input.value !== chosen;
            input.setCustomValidity(needsChoice ? "候補から地域を選ぶか、地域を空欄にしてください。" : "");
            const unsaved = needsChoice ? "　候補から選んでください。" :
                input.value === saved ? "" : "　未保存：" + (input.value || "地域を解除");
            field.querySelector(".region-choice").textContent = "保存済み：" + (saved || "未設定") + unsaved;
        }
        input.addEventListener("input", () => { chosen = saved; describe(); });
        regionPicker(input, field.querySelector(".region-search"), field.querySelector(".region-results"),
            field.querySelector('[role="status"]'), place => { chosen = place.name; describe(); });
        describe();
    }

    const panel = byId("weather-settings");
    if (panel) {
        const form = panel.closest("form");
        const switches = Object.fromEntries(["enabled", "calendar", "morning"].map(key => [key, byId("weather-" + key)]));
        const input = byId("weather-location");
        const clear = byId("weather-clear");
        const draft = SharedState.draft.weather;
        function showSettings() {
            for (const [key, toggle] of Object.entries(switches)) toggle.checked = draft[key];
            const saved = SharedState.get().preferences.weather.site;
            const changed = siteKey({site: saved}) !== siteKey(draft) || saved?.name !== draft.site?.name;
            byId("weather-selected").textContent = "保存済み：" + (saved?.name || "未設定") +
                (changed ? "　未保存：" + (draft.site?.name || "地域を解除") + "。「設定を保存」で反映します。" : "");
            clear.hidden = !draft.site;
        }
        for (const [key, toggle] of Object.entries(switches)) {
            toggle.addEventListener("change", () => { draft[key] = toggle.checked; });
        }
        function select(place) {
            draft.site = place;
            showSettings();
            form.dispatchEvent(new Event("change", {bubbles: true}));
        }
        const reset = regionPicker(input, byId("weather-search"), byId("weather-results"),
            byId("weather-settings-message"), select);
        clear.addEventListener("click", () => { reset(); input.value = ""; select(null); });
        document.addEventListener("shared-state-change", showSettings);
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
