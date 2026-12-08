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

const backgroundFieldset = document.querySelector('.settings-yokai-background');
const simpleBackgroundFieldset = document.querySelector('.settings-simple-background');
const simpleBackgroundSelect = document.querySelector('#simpleBackground');
const simpleBackgroundChoices = document.querySelectorAll('[data-simple-background-choice]');
function updateAppearance() {
    document.body.dataset.display = document.querySelector('[name="displayMode"]:checked').value;
    document.body.dataset.brightness = document.querySelector('[name="brightnessMode"]:checked').value;
    document.body.dataset.theme = simpleBackgroundSelect.value;
    if (/^#[0-9a-f]{6}$/i.test(simpleBackgroundSelect.value)) document.body.style.setProperty('--saved-theme-accent', simpleBackgroundSelect.value);
    backgroundFieldset.hidden = document.body.dataset.display === 'SIMPLE';
    simpleBackgroundFieldset.hidden = document.body.dataset.display !== 'SIMPLE';
    for (const choice of simpleBackgroundChoices) choice.setAttribute('aria-pressed', String(choice.dataset.simpleBackgroundChoice === simpleBackgroundSelect.value));
}
for (const choice of simpleBackgroundChoices) choice.addEventListener('click', () => { simpleBackgroundSelect.value = choice.dataset.simpleBackgroundChoice; updateAppearance(); });
simpleBackgroundSelect.addEventListener('change', updateAppearance);
document.querySelectorAll('[name="displayMode"], [name="brightnessMode"]').forEach(input => input.addEventListener('change', updateAppearance));
updateAppearance();

const companionSelect = document.querySelector('#companionCode');
const companionChoices = [...document.querySelectorAll('[data-companion-choice]')];
function updateCompanionChoices() {
    companionChoices.forEach(button => button.setAttribute('aria-pressed', String(button.dataset.companionChoice === companionSelect.value)));
}
companionChoices.forEach(button => button.addEventListener('click', () => {
    companionSelect.value = button.dataset.companionChoice;
    updateCompanionChoices();
}));
companionSelect.addEventListener('change', updateCompanionChoices);
updateCompanionChoices();
