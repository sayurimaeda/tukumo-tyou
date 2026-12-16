const templateEditor = document.getElementById("template-editor");
const templateRows = document.getElementById("template-rows");
const templateSave = document.getElementById("template-save");

document.getElementById("template-add-row").addEventListener("click", () => {
    const row = templateRows.firstElementChild.cloneNode(true);
    const task = row.querySelector("[data-template-task]");
    task.removeAttribute("id");
    task.value = "";
    row.querySelector("[data-template-daily]").checked = false;
    templateRows.append(row);
    task.focus();
});

templateRows.addEventListener("input", event => {
    if (event.target.matches("[data-template-task]")) {
        templateRows.querySelector("[data-template-task]").setCustomValidity("");
    }
});

templateEditor.addEventListener("submit", event => {
    const rows = [...templateRows.children].map(row => ({
        name: row.querySelector("[data-template-task]").value.trim(),
        daily: row.querySelector("[data-template-daily]").checked
    })).filter(row => row.name);
    if (!rows.length) {
        event.preventDefault();
        const first = templateRows.querySelector("[data-template-task]");
        first.setCustomValidity("お務めを1件以上書き入れてください。");
        first.reportValidity();
        return;
    }
    templateEditor.elements.items.value = rows.map(row => row.name).join("\n");
    templateEditor.elements.daily.value = rows.map(row => row.daily).join("\n");
});

templateSave.disabled = templateEditor.dataset.conflict === "true";
