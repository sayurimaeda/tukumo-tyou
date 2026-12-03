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
