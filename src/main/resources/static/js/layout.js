const menuToggle = document.querySelector(".menu-toggle");
const sidebar = menuToggle.closest(".app-sidebar");

menuToggle?.addEventListener("click", () => {
    const isOpen = menuToggle.getAttribute("aria-expanded") === "true";
    menuToggle.setAttribute("aria-expanded", String(!isOpen));
    sidebar.classList.toggle("is-menu-open", !isOpen);
});

sidebar?.addEventListener("keydown", event => {
    if (event.key === "Escape" && sidebar.classList.contains("is-menu-open") && menuToggle.offsetWidth) {
        menuToggle.click();
        menuToggle.focus();
    }
});

if (menuToggle && sidebar) {
    menuToggle.hidden = false;
    sidebar.classList.add("has-menu-toggle");
}

const noticeEnable = document.getElementById("notification-enable");
const noticeMessage = document.getElementById("notification-message");
const noticeRead = document.getElementById("notification-read");
const noticeReadStop = document.getElementById("notification-read-stop");
let latestNotice = "";
const tokyoParts = () => Object.fromEntries(new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Tokyo", year: "numeric", month: "2-digit", day: "2-digit"
}).formatToParts(new Date()).filter(p => p.type !== "literal").map(p => [p.type, p.value]));
const tokyoToday = () => { const p = tokyoParts(); return `${p.year}-${p.month}-${p.day}`; };

noticeEnable?.addEventListener("click", async () => {
    if (!("Notification" in window)) {
        noticeMessage.textContent = "このブラウザは通知に対応していません。画面内通知は利用できます。";
    } else {
        const permission = await Notification.requestPermission();
        if (permission === "granted") {
            localStorage.setItem("tsukumo-notifications", "enabled");
            noticeMessage.textContent = "朝7:00と夕方16:30の通知を有効にしました。このアプリを開いている間に通知します。";
        } else noticeMessage.textContent = "通知は許可されませんでした。ブラウザ設定を確認してください。";
    }
});
noticeRead?.addEventListener("click", () => {
    if (!latestNotice || !("speechSynthesis" in window)) return;
    const utterance = new SpeechSynthesisUtterance(latestNotice); utterance.lang = "ja-JP"; speechSynthesis.speak(utterance);
});
noticeReadStop?.addEventListener("click", () => window.speechSynthesis?.cancel());

async function sendDailyNotice(kind) {
    const response = await fetch("/api/todos");
    if (!response.ok) throw new Error("tasks unavailable");
    const todos = await response.json();
    const today = tokyoToday();
    const weekday = new Date(today + "T00:00:00Z").getUTCDay();
    const weekdaysWork = (Number(sidebar.dataset.workdays) & (1 << weekday)) !== 0;
    let holiday = false;
    if (sidebar.dataset.holidaysOff === "true" && weekdaysWork) {
        try {
            const holidayResponse = await fetch(`/api/holidays?from=${today}&to=${today}`);
            const holidays = await holidayResponse.json();
            holiday = Object.hasOwn(holidays, today);
        } catch { /* Keep the configured weekday behavior when the holiday service is unavailable. */ }
    }
    const working = weekdaysWork && !holiday;
    const explicitToday = t => t.scheduledDate === today || t.dueDate === today;
    const relevant = kind === "morning"
        ? todos.filter(t => (t.daily && working) || explicitToday(t))
        : todos.filter(t => t.progressStatus !== "COMPLETED" &&
            (!t.daily || working || explicitToday(t) || (t.dueDate && t.dueDate < today)));
    latestNotice = kind === "morning"
        ? `今日の予定は${relevant.length}件です。${relevant.slice(0, 5).map(t => t.taskName).join("、")}`
        : `未完了のタスクは${relevant.length}件です。${relevant.slice(0, 5).map(t => t.taskName).join("、")}`;
    noticeMessage.textContent = latestNotice;
    if (noticeRead) noticeRead.hidden = false;
    if (noticeReadStop) noticeReadStop.hidden = false;
    if ("Notification" in window && Notification.permission === "granted") new Notification("つくも帖", { body: latestNotice });
}

async function checkNoticeTime() {
    if (localStorage.getItem("tsukumo-notifications") !== "enabled") return;
    const p = Object.fromEntries(new Intl.DateTimeFormat("en-US", { timeZone: "Asia/Tokyo", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(new Date()).filter(x => x.type !== "literal").map(x => [x.type, x.value]));
    const time = `${p.hour}:${p.minute}`;
    const kind = time === "07:00" ? "morning" : time === "16:30" ? "evening" : null;
    const key = `tsukumo-notice-${tokyoToday()}-${time}`;
    if (!kind || localStorage.getItem(key)) return;
    localStorage.setItem(key, "sent");
    try { await sendDailyNotice(kind); } catch { noticeMessage.textContent = "予定を取得できず、通知を作成できませんでした。"; }
}
checkNoticeTime();
window.setInterval(checkNoticeTime, 20000);
