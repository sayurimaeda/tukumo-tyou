const SharedState = (() => {
    const sidebar = document.querySelector(".app-sidebar");
    const accountScope = sidebar.dataset.accountScope;
    const storageKey = key => `tsukumo-account-${accountScope}-${key}`;
    const csrfHeaders = (headers = {}) => sidebar.dataset.csrfToken
        ? {...headers, [sidebar.dataset.csrfHeader]: sidebar.dataset.csrfToken} : headers;
    let settings = JSON.parse(sidebar.dataset.sharedState);
    const initialRevision = settings.revision;
    const route = location.pathname.split(";", 1)[0];
    const scope = sidebar.dataset.sharedScope || "";
    const initialVersion = sidebar.dataset.sharedVersion;
    const settingsForm = document.querySelector("form.settings-form");
    const draftElement = document.getElementById("shared-settings-draft");
    const draft = draftElement ? JSON.parse(draftElement.dataset.preferences) : null;
    const originalDraft = JSON.stringify(draft);
    let explicitImport = false;
    let dirty = draftElement?.dataset.submitted === "true" || !!document.querySelector(".settings-page .flash.error");
    let request;

    function editing(event) {
        if (event.target instanceof Element && (event.target.closest("form") || event.target.form === settingsForm && settingsForm) &&
                !event.target.closest(".calendar")) dirty = true;
    }
    document.addEventListener("input", editing);
    document.addEventListener("change", editing);
    settingsForm?.closest(".settings-page")?.addEventListener("click", event => {
        if (event.target.closest("[data-background-choice], [data-simple-background-choice], [data-companion-choice], #voice-reset")) dirty = true;
    });

    function readLegacy(key) {
        try {
            const raw = localStorage.getItem(storageKey(key));
            if (raw === null) return { present: false, value: null };
            try { return { present: true, value: JSON.parse(raw) }; }
            catch { return { present: true, value: null }; }
        } catch { return { present: false, value: null }; }
    }

    function legacyCandidate() {
        const notices = readLegacy("tsukumo-notice-preferences");
        const voice = readLegacy("tsukumo-voice-preferences");
        let oldSwitch = null;
        try { oldSwitch = localStorage.getItem(storageKey("tsukumo-notifications")); } catch { /* No legacy storage available. */ }
        if (!notices.present && !voice.present && !["enabled", "disabled"].includes(oldSwitch)) return null;
        const timePattern = /^(?:[01]\d|2[0-3]):[0-5]\d$/;
        function notice(kind, time) {
            const old = notices.value?.[kind];
            return {
                enabled: typeof old?.enabled === "boolean" ? old.enabled : oldSwitch !== "disabled",
                time: typeof old?.time === "string" && timePattern.test(old.time) ? old.time : time
            };
        }
        function adjustment(value) {
            return Number.isFinite(value) && value >= 0.75 && value <= 1.25 &&
                Math.abs(value * 20 - Math.round(value * 20)) < 0.00001 ? value : null;
        }
        return {
            morning: notice("morning", "07:00"),
            evening: notice("evening", "16:30"),
            voice: {
                voiceMode: voice.value?.voiceMode === "standard" ? "standard" : "companion",
                toneMode: voice.value?.toneMode === "standard" ? "standard" : "companion",
                rate: adjustment(voice.value?.rate), pitch: adjustment(voice.value?.pitch)
            }
        };
    }

    const importPanel = document.getElementById("shared-settings-import");
    const candidate = importPanel ? legacyCandidate() : null;
    if (candidate && !settings.initialized && settings.available) {
        importPanel.hidden = false;
        function summary(label, notice) {
            return label + " " + notice.time + (notice.enabled ? " 有効" : " 無効");
        }
        const voice = candidate.voice;
        document.getElementById("shared-settings-import-summary").textContent = [
            summary("朝", candidate.morning), summary("夕", candidate.evening),
            voice.voiceMode === "standard" ? "標準音声" : "相棒の音声",
            voice.toneMode === "standard" ? "標準の口調" : "相棒の口調",
            "速度 " + (voice.rate ?? "初期値"), "高さ " + (voice.pitch ?? "初期値")
        ].join(" ／ ");
        document.getElementById("shared-settings-import-button").addEventListener("click", () => {
            Object.assign(draft.morning, candidate.morning);
            Object.assign(draft.evening, candidate.evening);
            Object.assign(draft.voice, candidate.voice);
            explicitImport = true;
            dirty = true;
            document.dispatchEvent(new Event("shared-preferences-draft"));
            document.getElementById("shared-settings-import-feedback").textContent =
                "読み込みました。内容を確認して「設定を保存」を押してください。";
        });
    }
    const reports = document.getElementById("reports-enabled");
    if (reports && draft) {
        reports.checked = draft.reportsEnabled === true;
        reports.addEventListener("change", () => { draft.reportsEnabled = reports.checked; });
    }
    const suggestions = document.getElementById("template-suggestions");
    if (suggestions && draft) {
        suggestions.checked = draft.templateSuggestions !== false;
        suggestions.addEventListener("change", () => { draft.templateSuggestions = suggestions.checked; });
    }
    settingsForm?.addEventListener("submit", () => {
        if (explicitImport || draftElement.dataset.submitted === "true" || JSON.stringify(draft) !== originalDraft) {
            settingsForm.elements.sharedPreferences.value = JSON.stringify(draft);
        }
    });

    function canReload() {
        const readPage = scope !== "" || route === "/settings";
        return readPage && !dirty && !document.hidden &&
            !document.querySelector("dialog[open], #voice-confirm:not([hidden]), .calendar-more-button[aria-expanded='true']") &&
            !(route === "/" && document.activeElement?.closest(".home-voice, .home-notice, .today-list")) &&
            !document.querySelector("#daily-in-grid:checked") &&
            !document.activeElement?.matches("input, select, textarea, [contenteditable='true']") &&
            !window.speechSynthesis?.speaking && !window.speechSynthesis?.pending &&
            document.getElementById("voice-start")?.textContent !== "音声操作を停止";
    }

    function refresh({ reload = true } = {}) {
        if (document.hidden) return Promise.resolve();
        if (request) return request;
        request = (async () => {
            try {
                const response = await fetch("/api/shared-state?" + new URLSearchParams({ scope }), { cache: "no-store" });
                if (!response.ok) return;
                const next = await response.json();
                if (next.accountScope !== accountScope) {
                    location.reload();
                    return;
                }
                settings = next.settings;
                document.dispatchEvent(new Event("shared-state-change"));
                if (settings.initialized && importPanel) importPanel.hidden = true;
                const changed = settings.revision !== initialRevision ||
                    (initialVersion !== undefined && next.pageVersion !== initialVersion);
                if (reload && changed && canReload()) location.reload();
            } catch {
                // Preserve the last good settings and page while the connection is unavailable.
            }
        })().finally(() => { request = null; });
        return request;
    }

    document.addEventListener("visibilitychange", () => { if (!document.hidden) refresh(); });
    window.addEventListener("pageshow", event => { if (event.persisted) refresh(); });
    window.setInterval(refresh, 30000);
    return { get: () => settings, draft, refresh, storageKey, csrfHeaders };
})();
