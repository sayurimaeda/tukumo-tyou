const JapaneseSpeech = (() => {
    const engine = window.speechSynthesis;
    const Utterance = window.SpeechSynthesisUtterance;
    const standard = { rate: 1, pitch: 1 };
    const companions = {
        kappa: {
            rate: 1.10, pitch: 1.15
        },
        "bake-tanuki": {
            rate: 0.90, pitch: 0.85
        },
        "old-ledger": {
            rate: 1, pitch: 1.10, preferFeminineVoice: true
        },
        "patchwork-mask": {
            rate: 0.90, pitch: 1.05
        }
    };
    let generation = 0;
    let clearVoiceWait = null;

    function profileFor(companion) {
        return Object.hasOwn(companions, companion) ? companions[companion] : standard;
    }

    function parameters(companion, preferences) {
        const profile = preferences.voiceMode === "companion"
            ? profileFor(companion) : standard;
        return {
            rate: preferences.rate ?? profile.rate,
            pitch: preferences.pitch ?? profile.pitch,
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

    function selectedVoice(companion, available, preferCompanion) {
        const japanese = japaneseVoices(available);
        const feminine = preferCompanion && profileFor(companion).preferFeminineVoice
            ? japanese.find(voice => /\b(?:female|feminine|haruka|ayumi|kyoko|nanami|sayaka|mizuki|shiori)\b|女性|女声|はるか|あゆみ|きょうこ|ななみ/i.test(voice.name))
            : null;
        return feminine ?? japanese.find(voice => voice.default) ?? japanese[0] ?? null;
    }

    function voiceDescription(companion, voiceMode) {
        const available = voices();
        if (!available.length) return "端末の音声一覧を読み込み中です";
        const voice = selectedVoice(companion, available, voiceMode === "companion");
        return voice ? `${voice.name}（${voice.lang}）` : "日本語音声なし（端末の標準音声を使用）";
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
                const { rate, pitch } = parameters(savedCompanion, options);
                const message = typeof text === "string" ? text : SpeechText.render(text, context, savedCompanion, options.toneMode);
                const name = options.toneMode === "companion" && Object.hasOwn(companions, savedCompanion)
                    && ["today", "progress", "query"].includes(context)
                    ? document.getElementById("account-display-name")?.textContent : null;
                const utterance = new Utterance(name ? name + "さん、" + message : message);
                utterance.lang = "ja-JP";
                utterance.rate = rate;
                utterance.pitch = pitch;
                // Web Speech has no gender field. Use only recognizable name hints.
                utterance.voice = selectedVoice(savedCompanion, available, options.voiceMode === "companion");
                if (context === "preview") {
                    const selected = utterance.voice;
                    report(selected ? `試聴中の音声: ${selected.name}（${selected.lang}）` : "日本語音声が見つからないため、端末の標準音声で試聴します。");
                }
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
    return { play, stop, parameters, voiceDescription };
})();
