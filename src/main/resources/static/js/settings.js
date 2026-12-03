const backgroundSelect = document.querySelector("#backgroundKey");
const backgroundChoices = document.querySelectorAll("[data-background-choice]");

function updateBackgroundChoices() {
    document.body.dataset.background = backgroundSelect.value;
    for (const choice of backgroundChoices) {
        choice.setAttribute("aria-pressed", String(choice.dataset.backgroundChoice === backgroundSelect.value));
    }
}

for (const choice of backgroundChoices) {
    choice.addEventListener("click", () => {
        backgroundSelect.value = choice.dataset.backgroundChoice;
        updateBackgroundChoices();
    });
}
backgroundSelect.addEventListener("change", updateBackgroundChoices);
updateBackgroundChoices();

const buttonDesign = document.querySelector("#button-design");
const buttonPreview = document.querySelector("#button-preview");
const buttonPreviewTitle = document.querySelector("#button-preview-title");

buttonDesign.addEventListener("change", event => {
    const choice = event.target;
    if (choice.name !== "buttonStyle") return;

    buttonPreview.dataset.buttonStyle = choice.value;
    const label = choice.closest(".button-choice").querySelector(".choice-label").textContent;
    buttonPreviewTitle.textContent = `プレビュー：${label}`;
});

const workdays = [...document.querySelectorAll('.workday-choices input')];
function updateWorkdays() {
    const off = workdays.filter(input => !input.checked)
        .map(input => input.closest('label').textContent.trim() + '曜日');
    document.querySelector('#workday-summary').textContent =
        '勤務日：週' + (7 - off.length) + '日　休日：' + (off.join('・') || 'なし');
}
workdays.forEach(input => input.addEventListener('change', updateWorkdays));
updateWorkdays();