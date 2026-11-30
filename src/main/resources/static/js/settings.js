const backgroundSelect = document.querySelector("#backgroundKey");
const backgroundPreview = document.querySelector("#preview-background");
const backgroundCaption = document.querySelector("#preview-caption");
const backgroundChoices = document.querySelectorAll("[data-background-choice]");

function updateBackgroundPreview() {
    backgroundPreview.dataset.background = backgroundSelect.value;
    backgroundCaption.textContent = `選択中の背景：${backgroundSelect.selectedOptions[0].textContent}`;
    for (const choice of backgroundChoices) {
        choice.setAttribute("aria-pressed", String(choice.dataset.backgroundChoice === backgroundSelect.value));
    }
}

for (const choice of backgroundChoices) {
    choice.addEventListener("click", () => {
        backgroundSelect.value = choice.dataset.backgroundChoice;
        updateBackgroundPreview();
    });
}
backgroundSelect.addEventListener("change", updateBackgroundPreview);
updateBackgroundPreview();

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
