const JapaneseSpeech = (() => {
    const engine = window.speechSynthesis;
    const Utterance = window.SpeechSynthesisUtterance;
    const standard = { rate: 1, pitch: 1, voiceIndex: 0 };
    const companions = {
        kappa: {
            rate: 1.10, pitch: 1.15, voiceIndex: 0
        },
        "bake-tanuki": {
            rate: 0.90, pitch: 0.85, voiceIndex: 1
        },
        "old-ledger": {
            rate: 1, pitch: 1.10, voiceIndex: 0, preferFeminineVoice: true
        },
        "patchwork-mask": {
            rate: 0.90, pitch: 1.05, voiceIndex: 3
        }
    };
    let generation = 0;
    let clearVoiceWait = null;

    function profileFor(companion) {
        return Object.hasOwn(companions, companion) ? companions[companion] : standard;
    }

    function parameters(companion, preferences, hasJapaneseVoice = true) {
        const profile = preferences.voiceMode === "companion" && hasJapaneseVoice
            ? profileFor(companion) : standard;
        return {
            rate: preferences.rate ?? profile.rate,
            pitch: preferences.pitch ?? profile.pitch,
            voiceIndex: profile.voiceIndex,
            preferFeminineVoice: profile.preferFeminineVoice
        };
    }

    function voices() {
        try { return engine?.getVoices() ?? []; } catch { return []; }
    }

    function japaneseVoices(available) {
        const priority = voice => (voice.lang.toLowerCase() === "ja-jp" ? 2 : 0) + (voice.default ? 1 : 0);
        return available.filter(voice => /^ja(?:-|$)/i.test(voice.lang))
            .sort((first, second) => priority(second) - priority(first));
    }

    function stop() {
        generation++;
        clearVoiceWait?.();
        engine?.cancel();
    }

    function play(text, report, { context, companion, preferences } = {}) {
        if (!engine || !Utterance) {
            report("このブラウザーは読み上げに対応していません。");
            return;
        }
        stop();
        const request = generation;
        const failed = "読み上げを開始できませんでした。端末の音声設定を確認してください。";
        const savedCompanion = companion ?? SharedState.get().companionCode;
        const options = preferences ?? SharedState.get().preferences.voice;
        function speak(available) {
            if (request !== generation) return;
            try {
                const japanese = japaneseVoices(available);
                const { rate, pitch, voiceIndex, preferFeminineVoice } = parameters(savedCompanion, options, japanese.length > 0);
                const message = typeof text === "string" ? text : SpeechText.render(text, context, savedCompanion, options.toneMode);
                const name = options.toneMode === "companion" && Object.hasOwn(companions, savedCompanion)
                    && ["today", "progress", "query"].includes(context)
                    ? document.getElementById("account-display-name")?.textContent : null;
                const utterance = new Utterance(name ? name + "さん、" + message : message);
                utterance.lang = "ja-JP";
                utterance.rate = rate;
                utterance.pitch = pitch;
                // Web Speech has no gender field. Use only recognizable name hints.
                const feminine = preferFeminineVoice ? japanese.find(voice =>
                    /\b(?:female|feminine|haruka|ayumi|kyoko|nanami|sayaka|mizuki|shiori)\b|女性|女声|はるか|あゆみ|きょうこ|ななみ/i.test(voice.name)) : null;
                utterance.voice = feminine ?? japanese[voiceIndex] ?? japanese[0] ?? null;
                utterance.onerror = ({ error }) => {
                    if (request === generation && error !== "canceled" && error !== "interrupted") report(failed);
                };
                engine.speak(utterance);
            } catch {
                report(failed);
            }
        }

        const available = voices();
        if (available.length || !engine.addEventListener) {
            speak(available);
            return;
        }
        function onVoicesChanged() {
            const updated = voices();
            if (!updated.length) return;
            clearVoiceWait();
            speak(updated);
        }
        const timeout = window.setTimeout(() => {
            clearVoiceWait();
            speak(voices());
        }, 300);
        clearVoiceWait = () => {
            window.clearTimeout(timeout);
            engine.removeEventListener("voiceschanged", onVoicesChanged);
            clearVoiceWait = null;
        };
        engine.addEventListener("voiceschanged", onVoicesChanged);
    }

    voices(); // Start loading voices before the first interaction.
    return { play, stop, parameters };
})();
