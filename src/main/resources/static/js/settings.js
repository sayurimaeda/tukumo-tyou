const backgroundValue = document.querySelector("#backgroundKey");
const backgroundChoices = document.querySelectorAll("[data-background-choice]");

function updateBackgroundChoices() {
    document.body.dataset.background = backgroundValue.value;
    for (const choice of backgroundChoices) {
        choice.setAttribute("aria-pressed", String(choice.dataset.backgroundChoice === backgroundValue.value));
    }
}

for (const choice of backgroundChoices) {
    choice.addEventListener("click", () => {
        backgroundValue.value = choice.dataset.backgroundChoice;
        updateBackgroundChoices();
    });
}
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

const backgroundFieldset = document.querySelector('.settings-yokai-background');
const simpleBackgroundFieldset = document.querySelector('.settings-simple-background');
const simpleBackgroundValue = document.querySelector('#simpleBackground');
const simpleBackgroundChoices = document.querySelectorAll('[data-simple-background-choice]');
function updateAppearance() {
    document.body.dataset.display = document.querySelector('[name="displayMode"]:checked').value;
    document.body.dataset.brightness = document.querySelector('[name="brightnessMode"]:checked').value;
    document.body.dataset.theme = simpleBackgroundValue.value;
    if (/^#[0-9a-f]{6}$/i.test(simpleBackgroundValue.value)) document.body.style.setProperty('--saved-theme-accent', simpleBackgroundValue.value);
    backgroundFieldset.hidden = document.body.dataset.display === 'SIMPLE';
    simpleBackgroundFieldset.hidden = document.body.dataset.display !== 'SIMPLE';
    for (const choice of simpleBackgroundChoices) choice.setAttribute('aria-pressed', String(choice.dataset.simpleBackgroundChoice === simpleBackgroundValue.value));
}
for (const choice of simpleBackgroundChoices) choice.addEventListener('click', () => { simpleBackgroundValue.value = choice.dataset.simpleBackgroundChoice; updateAppearance(); });
document.querySelectorAll('[name="displayMode"], [name="brightnessMode"]').forEach(input => input.addEventListener('change', updateAppearance));
updateAppearance();

const companionValue = document.querySelector('#companionCode');
const companionChoices = [...document.querySelectorAll('[data-companion-choice]')];
function updateCompanionChoices() {
    companionChoices.forEach(button => button.setAttribute('aria-pressed', String(button.dataset.companionChoice === companionValue.value)));
}
companionChoices.forEach(button => button.addEventListener('click', () => {
    companionValue.value = button.dataset.companionChoice;
    updateCompanionChoices();
    companionValue.dispatchEvent(new Event("change"));
}));
updateCompanionChoices();
