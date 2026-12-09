(() => {
    const dialog = document.getElementById("notice-history-dialog");
    if (!dialog) return;

    const byId = id => document.getElementById(id);
    const list = byId("notice-history-list");
    const template = byId("notice-history-item");
    const trigger = byId("notice-history-open");
    const readAll = byId("notice-history-read-all");
    const stop = byId("notice-history-stop");
    const status = byId("notice-history-status");
    const dialogStatus = byId("notice-dialog-status");
    const latest = byId("notice-history-latest");
    const empty = byId("notice-history-empty");
    const path = "/api/notice-history";
    const typeName = {morning: "朝のお触れ", evening: "夕のお触れ"};
    const timeFormat = new Intl.DateTimeFormat("ja-JP", {
        timeZone: "Asia/Tokyo", month: "numeric", day: "numeric", hour: "2-digit", minute: "2-digit"
    });
    let entries = [];
    let version;
    let requestNumber = 0;
    let updating = false;

    function report(node, text) {
        node.textContent = text;
        node.hidden = !text;
    }

    function time(node, entry) {
        node.dateTime = entry.occurredAt + "+09:00";
        node.textContent = timeFormat.format(new Date(node.dateTime));
    }

    function render() {
        const current = entries[0];
        const unread = entries.filter(entry => !entry.readFlag).length;
        latest.hidden = !current;
        const hasWeather = entry => Boolean(entry?.speechFacts && JSON.parse(entry.speechFacts).weather);
        byId("notice-latest-weather-source").hidden = !hasWeather(current);
        byId("notice-list-weather-source").hidden = !entries.some(hasWeather);
        empty.hidden = Boolean(current);
        byId("notice-history-list-empty").hidden = Boolean(current);
        byId("notice-unread-count").textContent = `未読 ${unread}件`;
        readAll.disabled = updating || unread === 0;
        if (current) {
            byId("notice-latest-kind").textContent = typeName[current.kind];
            byId("notice-latest-content").textContent = current.content;
            time(byId("notice-latest-time"), current);
        }
        if (!dialog.open) return;
        const focused = document.activeElement;
        const focusKey = focused?.closest("li")?.dataset.noticeId;
        const focusAction = focused?.getAttribute("data-notice-action");
        const fragment = document.createDocumentFragment();
        for (const entry of entries) {
            const item = template.content.firstElementChild.cloneNode(true);
            const key = `${entry.noticeDate}/${entry.kind}`;
            item.dataset.noticeId = key;
            item.querySelector("[data-notice-kind]").textContent = typeName[entry.kind];
            time(item.querySelector("time"), entry);
            item.querySelector("[data-notice-unread]").textContent = entry.readFlag ? "既読" : "未読";
            item.querySelector("[data-notice-content]").textContent = entry.content;
            const read = item.querySelector("[data-notice-read]");
            read.dataset.noticeAction = "read";
            read.hidden = entry.readFlag;
            read.addEventListener("click", () => change(`/${key}/read`, "PUT"));
            const play = item.querySelector("[data-notice-play]");
            play.dataset.noticeAction = "play";
            play.hidden = !entry.speechFacts;
            play.addEventListener("click", () => {
                report(dialogStatus, "");
                JapaneseSpeech.play(JSON.parse(entry.speechFacts), text => report(dialogStatus, text), {context: entry.kind});
                stop.hidden = false;
                if (!entry.readFlag) void change(`/${key}/read`, "PUT");
            });
            const remove = item.querySelector("[data-notice-delete]");
            remove.dataset.noticeAction = "delete";
            remove.addEventListener("click", () => change(`/${key}`, "DELETE"));
            fragment.append(item);
        }
        const scroll = list.parentElement.scrollTop;
        list.replaceChildren(fragment);
        list.parentElement.scrollTop = scroll;
        if (focusKey) {
            const item = Array.from(list.children).find(element => element.dataset.noticeId === focusKey);
            const action = item?.querySelector(`[data-notice-action="${focusAction}"]:not([hidden])`);
            (action ?? item?.querySelector("[data-notice-delete]") ?? byId("notice-history-title")).focus({preventScroll: true});
        }
    }

    async function refresh() {
        const request = ++requestNumber;
        try {
            const response = await fetch(path, {cache: "no-store"});
            if (!response.ok) throw new Error("History unavailable");
            const next = await response.json();
            if (request !== requestNumber) return;
            const nextVersion = JSON.stringify(next);
            const changed = nextVersion !== version;
            entries = next;
            version = nextVersion;
            report(status, "");
            if (changed) render();
        } catch {
            if (request !== requestNumber) return;
            if (!version) empty.hidden = true;
            report(status, "お触れの履歴を取得できませんでした。");
            if (dialog.open) report(dialogStatus, "お触れの履歴を取得できませんでした。");
        }
    }

    async function change(suffix, method) {
        if (updating) return;
        updating = true;
        readAll.disabled = true;
        try {
            const response = await fetch(path + suffix, {method, headers: SharedState.csrfHeaders()});
            if (!response.ok) throw new Error("History update failed");
            await refresh();
        } catch {
            report(dialogStatus, "お触れを更新できませんでした。");
        } finally {
            updating = false;
            readAll.disabled = entries.every(entry => entry.readFlag);
        }
    }

    trigger.addEventListener("click", event => {
        event.preventDefault();
        report(dialogStatus, "");
        dialog.showModal();
        render();
        void refresh();
    });
    dialog.addEventListener("close", () => {
        if (!stop.hidden) JapaneseSpeech.stop();
        stop.hidden = true;
    });
    readAll.addEventListener("click", () => change("/read", "PUT"));
    stop.addEventListener("click", () => JapaneseSpeech.stop());
    document.addEventListener("notice-history-change", refresh);
    document.addEventListener("notice-history-save-error", () => report(status, "お触れを履歴に保存できませんでした。"));
    document.addEventListener("visibilitychange", () => { if (!document.hidden) void refresh(); });
    window.addEventListener("focus", refresh);
    window.setInterval(() => { if (!document.hidden) void refresh(); }, 20000);
    void refresh();
})();
