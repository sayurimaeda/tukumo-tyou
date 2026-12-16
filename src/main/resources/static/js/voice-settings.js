(() => {
    const companion = document.getElementById("companionCode");
    const voiceMode = document.getElementById("voice-mode");
    const toneMode = document.getElementById("voice-tone");
    const feedback = document.getElementById("voice-settings-message");
    const deviceName = document.getElementById("voice-device-name");
    const sliders = { rate: document.getElementById("voice-rate"), pitch: document.getElementById("voice-pitch") };
    const outputs = { rate: document.getElementById("voice-rate-value"), pitch: document.getElementById("voice-pitch-value") };

    function report(message) {
        feedback.textContent = message;
        feedback.hidden = !message;
    }

    const draft = SharedState.draft.voice;

    function updateSliders() {
        const values = JapaneseSpeech.parameters(companion.value, draft);
        for (const [axis, input] of Object.entries(sliders)) {
            input.value = values[axis];
            outputs[axis].value = values[axis].toFixed(2) + "倍" + (draft[axis] === null ? "（初期値）" : "");
            input.setAttribute("aria-valuetext", outputs[axis].value);
        }
        deviceName.textContent = JapaneseSpeech.voiceDescription(companion.value, draft.voiceMode);
    }
    companion.addEventListener("change", updateSliders);
    voiceMode.addEventListener("change", () => {
        draft.voiceMode = voiceMode.value;
        updateSliders();
    });
    toneMode.addEventListener("change", () => { draft.toneMode = toneMode.value; });
    for (const [axis, input] of Object.entries(sliders)) {
        input.addEventListener("input", () => {
            draft[axis] = input.valueAsNumber;
            updateSliders();
        });
    }
    document.getElementById("voice-reset").addEventListener("click", () => {
        draft.rate = null;
        draft.pitch = null;
        updateSliders();
    });
    document.getElementById("voice-preview").addEventListener("click", () => {
        report("");
        JapaneseSpeech.play(null, report, {
            context: "preview",
            companion: companion.value,
            preferences: draft
        });
    });
    document.getElementById("voice-preview-stop").addEventListener("click", () => JapaneseSpeech.stop());
    function showDraft() {
        voiceMode.value = draft.voiceMode;
        toneMode.value = draft.toneMode;
        updateSliders();
    }
    document.addEventListener("shared-preferences-draft", showDraft);
    window.speechSynthesis?.addEventListener("voiceschanged", updateSliders);
    showDraft();
})();
