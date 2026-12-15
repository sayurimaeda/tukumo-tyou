document.querySelectorAll(".template-use").forEach(form => {
    const {start, days, workEnd, acceptEnd} = form.elements;
    const message = form.querySelector(".estimate");
    const confirmation = form.querySelector(".manual-end");
    let computed = "", manuallyEdited = false, timer, revision = 0;
    function compare() {
        const differs = !!(computed && workEnd.value && workEnd.value !== computed);
        confirmation.hidden = !differs;
        acceptEnd.required = differs;
        acceptEnd.checked = false;
        message.textContent = (message.dataset.explanation || "") +
            (differs ? " 手入力の終了日と違います。確認してください。" : "");
    }
    function estimate() {
        const current = ++revision;
        clearTimeout(timer);
        computed = "";
        message.dataset.explanation = "";
        if (!manuallyEdited) workEnd.value = "";
        compare();
        if (!start.value || !days.value || !days.validity.valid) return;
        message.textContent = "終了日を計算しています。";
        timer = setTimeout(async () => {
            try {
                const params = new URLSearchParams({start:start.value, days:days.value});
                const response = await fetch(form.dataset.estimate + "?" + params, {cache:"no-store"});
                if (!response.ok) throw new Error(response.status===400 ? await response.text() : "");
                const data = await response.json();
                if (current !== revision) return;
                computed = data.end;
                if (!manuallyEdited) workEnd.value = computed;
                message.dataset.explanation = (data.startsOnDayOff ? "開始日は休日です。日付を変えず、最初の勤務日から数えます。" : "") + " 計算上の終了日は " + computed + " です。";
                compare();
            } catch (error) {
                if (current === revision) message.textContent = error.message || "終了日を計算できませんでした。";
            }
        },300);
    }
    start.addEventListener("input", estimate);
    days.addEventListener("input", estimate);
    workEnd.addEventListener("input", () => { manuallyEdited = !!workEnd.value; compare(); });
    form.addEventListener("invalid", () => { form.querySelector("details").open = true; }, true);
    compare();
});
