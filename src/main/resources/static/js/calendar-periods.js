// Date-only periods include the final day. A timed event ending at midnight
// does not occupy the next day. Compare local calendar dates, never browser zones.
function calendarPeriod(todo) {
    if (todo.startsAt && todo.endsAt) {
        let last = todo.endsAt.slice(0,10);
        if (/T00:00(?::00(?:\.0+)?)?$/.test(todo.endsAt)) {
            const midnight = new Date(last + "T00:00:00Z");
            midnight.setUTCDate(midnight.getUTCDate()-1);
            last = midnight.toISOString().slice(0,10);
        }
        return [todo.startsAt.slice(0,10),last];
    }
    return [todo.scheduledDate,todo.workEnd || todo.scheduledDate];
}

function calendarTime(todo, day) {
    const begin = todo.startsAt.slice(0,10) === day ? todo.startsAt.slice(11,16) : "継続";
    const end = todo.endsAt.slice(0,10) === day ? todo.endsAt.slice(11,16) :
        calendarPeriod(todo)[1] === day ? "24:00" : "翌日へ";
    return begin + " ～ " + end;
}

function calendarReturnContext(focus, fields = {}) {
    const calendar = document.querySelector(".calendar");
    if (!calendar?.dataset.from) return new URLSearchParams(fields);
    return new URLSearchParams({
        ...fields,
        fromCalendar: "true",
        calendarView: calendar.dataset.view,
        calendarFrom: calendar.dataset.from,
        calendarFocus: focus || calendar.dataset.from
    });
}

function calendarEditUrl(todo, focus) {
    const path = "/todos/" + todo.todoId + "/edit";
    const context = calendarReturnContext(focus);
    return context.size ? path + "?" + context : path;
}

function drawCalendarPeriods(todos) {
    const cells = [...document.querySelectorAll(".calendar-cell")];
    const genres = new Map([...document.querySelectorAll("#calendar-genres li")].map(n=>[n.dataset.id,n.dataset]));
    const sites = new Map([...document.querySelectorAll("#calendar-sites li")].map(n=>[n.dataset.id,n.textContent]));
    const dialog = document.getElementById("period-detail");
    const twoStep = document.querySelector(".app-sidebar")?.dataset.twoStep === "true";
    const pretty = text => text ? text.replace("T"," ").slice(0,16) : "未設定";
    function show(todo, genre, date) {
        const state = todo.progressStatus === "COMPLETED" ? "完了" : twoStep ? "未完了" :
            todo.progressStatus === "IN_PROGRESS" ? "進行中" : "未着手";
        dialog.querySelector("h2").textContent = todo.taskName;
        dialog.querySelector("p").textContent = [
            "開始　" + pretty(todo.startsAt || todo.scheduledDate),
            "終了　" + pretty(todo.endsAt || todo.workEnd),
            "期限　" + pretty(todo.dueDate), "状態　" + state,
            "現場　" + (sites.get(String(todo.todoId)) || "未設定"),
            "ジャンル　" + (genre?.name || "未設定"), todo.detailMemo || ""
        ].join("\n");
        dialog.querySelector("a").href = calendarEditUrl(todo, date);
        dialog.showModal();
    }
    const spans = todos.filter(t=>{const [a,b]=calendarPeriod(t);return a && b>a;});
    for (let index=0; index<cells.length; index+=7) {
        const week = cells.slice(index,index+7);
        const strip = document.createElement("div");
        strip.className = "period-strip";
        let row = 0;
        for (const todo of spans) {
            const [start,end] = calendarPeriod(todo);
            const days = week.filter(c=>c.dataset.date>=start && c.dataset.date<=end);
            if (!days.length) continue;
            const first = days[0], last = days[days.length-1];
            const genre = genres.get(todo.genreId);
            const button = document.createElement("button");
            button.type = "button";
            button.className = "period-band";
            button.style.gridColumn = (week.indexOf(first)+1) + " / span " + days.length;
            button.style.gridRow = String(++row);
            if (genre?.color) button.style.setProperty("--genre", genre.color);
            const range = document.createElement("small");
            range.textContent = first.dataset.date.slice(5).replace("-","/") +
                (last===first ? "" : "〜" + last.dataset.date.slice(5).replace("-","/"));
            button.append(range,document.createTextNode(todo.taskName));
            button.addEventListener("click",()=>show(todo, genre, first.dataset.date));
            strip.append(button);
        }
        if (row) week[week.length-1].after(strip);
    }
}
