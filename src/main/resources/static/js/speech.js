const JapaneseSpeech = (() => {
    const engine = window.speechSynthesis;
    const Utterance = window.SpeechSynthesisUtterance;

    function stop() {
        engine?.cancel();
    }

    function play(text, report) {
        if (!engine || !Utterance) {
            report("このブラウザーは読み上げに対応していません。");
            return;
        }
        try {
            stop();
            const utterance = new Utterance(text);
            utterance.lang = "ja-JP";
            utterance.rate = 1;
            utterance.voice = engine.getVoices().find(voice => /^ja(?:-|$)/i.test(voice.lang)) ?? null;
            utterance.onerror = ({ error }) => {
                if (error !== "canceled" && error !== "interrupted") {
                    report("読み上げを開始できませんでした。端末の音声設定を確認してください。");
                }
            };
            engine.speak(utterance);
        } catch {
            report("読み上げを開始できませんでした。端末の音声設定を確認してください。");
        }
    }

    return { play, stop };
})();
