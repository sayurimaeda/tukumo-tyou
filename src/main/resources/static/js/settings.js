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
const themeSelect = document.querySelector('#themeColor');
const simpleBackgroundSelect = document.querySelector('#simpleBackground');
const simpleBackgroundChoices = document.querySelectorAll('[data-simple-background-choice]');
function updateAppearance() {
    document.body.dataset.display = document.querySelector('[name="displayMode"]:checked').value;
    document.body.dataset.brightness = document.querySelector('[name="brightnessMode"]:checked').value;
    document.body.dataset.theme = themeSelect.value;
    if (/^#[0-9a-f]{6}$/i.test(themeSelect.value)) {
        document.body.style.setProperty('--saved-theme-accent', themeSelect.value);
    } else {
        document.body.style.removeProperty('--saved-theme-accent');
    }
    // Keep the select enabled so a hidden landscape selection is still submitted.
    backgroundFieldset.hidden = document.body.dataset.display === 'SIMPLE';
    simpleBackgroundFieldset.hidden = document.body.dataset.display !== 'SIMPLE';
    simpleBackgroundSelect.value = themeSelect.value;
    for (const choice of simpleBackgroundChoices) {
        choice.setAttribute('aria-pressed', String(choice.dataset.simpleBackgroundChoice === themeSelect.value));
    }
}
for (const choice of simpleBackgroundChoices) {
    choice.addEventListener('click', () => {
        themeSelect.value = choice.dataset.simpleBackgroundChoice;
        updateAppearance();
    });
}
simpleBackgroundSelect.addEventListener('change', () => {
    themeSelect.value = simpleBackgroundSelect.value;
    updateAppearance();
});
document.querySelectorAll('[name="displayMode"], [name="brightnessMode"]').forEach(input =>
    input.addEventListener('change', updateAppearance));
themeSelect.addEventListener('change', updateAppearance);
updateAppearance();
