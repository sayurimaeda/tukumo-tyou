const voiceMessage = document.getElementById("voice-message");
const voiceConfirm = document.getElementById("voice-confirm");
const voiceText = document.getElementById("voice-text");
const voiceStart = document.getElementById("voice-start");
const voiceUpdatedTodo = document.getElementById("voice-updated-todo");
const voiceSave = document.getElementById("voice-save");
const readProgress = document.getElementById("read-progress");
const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
let activeRecognition = null;
let recognizedTask = "";
let voicePlanToken=null;
let voiceQueryGeneration=0;
const voiceUpdate=document.getElementById('voice-update-confirm');
function clearVoicePlan(){voicePlanToken=null;if(voiceUpdate)voiceUpdate.hidden=true;}
async function extraVoiceQuery(transcript){
    const generation=++voiceQueryGeneration;clearVoicePlan();voiceConfirm.hidden=true;
    reportVoice('認識内容：'+transcript+'。確認しています…');
    try{
        const response=await fetch('/api/voice-query/preview',{method:'POST',headers:SharedState.csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({transcript})});
        const result=await response.json();if(generation!==voiceQueryGeneration)return;
        reportVoice(result.message??'案内できませんでした。');
        if(response.ok&&result.token){voicePlanToken=result.token;document.getElementById('voice-update-description').textContent=result.message;voiceUpdate.hidden=false;document.getElementById('voice-update-apply').focus();}
        else {
            const state=SharedState.get();
            const spoken=result.facts?SpeechText.render(result.facts,'query',state.companionCode,state.preferences.voice.toneMode):result.message;
            JapaneseSpeech.play(spoken,reportVoice,{context:'query',companion:state.companionCode,preferences:state.preferences.voice});
        }
    }catch{if(generation===voiceQueryGeneration)reportVoice('追加コマンドを処理できませんでした。通信と認証を確認してください。');}
}
document.getElementById('voice-update-cancel')?.addEventListener('click',()=>{
    clearVoicePlan();
    voiceStart.focus({preventScroll: true});
    reportVoice('進捗変更を取り消しました。');
});
document.getElementById('voice-update-apply')?.addEventListener('click',async()=>{
    if(!voicePlanToken)return;const token=voicePlanToken;clearVoicePlan();voiceStart.disabled=true;voiceSave.disabled=true;
    try {
        const response = await fetch('/api/voice-query/apply?' + new URLSearchParams({token}), {
            method: 'POST', headers: SharedState.csrfHeaders()
        });
        const result = await response.json();
        if (response.ok) {
            speakVoiceFeedback(result.message ?? '進捗を更新しました。');
            const row = document.getElementById("home-todo-" + result.updatedTodoId);
            if (row && voiceUpdatedTodo) {
                voiceUpdatedTodo.href = "#" + row.id;
                voiceUpdatedTodo.hidden = false;
            }
        }
        else reportVoice(result.message ?? '変更できませんでした。');
    }
    catch{reportVoice('変更結果を確認できません。お務め帖で最新の状態を確認してください。');}
    finally {
        voiceStart.disabled = false;
        voiceSave.disabled = false;
        if (document.activeElement === document.body) voiceStart.focus({preventScroll: true});
    }
});

function reportVoice(text) {
    voiceMessage.textContent = text;
}

function speakVoiceFeedback(message) {
    reportVoice(message);
    JapaneseSpeech.play({ message }, reportVoice, { context: "feedback" });
}

const todayFacts = JSON.parse(readProgress.dataset.speechFacts);
const progressFacts = { ...todayFacts, tasks: [] };

function applyTranscript(transcript) {
    const weatherCommand = transcript.trim();
    if(/^(タスクを登録|タスク登録|登録して)/.test(weatherCommand)){
        recognizedTask=weatherCommand.replace(/^(タスクを登録|タスク登録|登録して)\s*/, '').trim();
        clearVoicePlan();
        if(!recognizedTask){reportVoice('登録するお務めの名前を話してください。');return;}
        voiceText.value=recognizedTask;voiceConfirm.hidden=false;voiceText.focus();reportVoice('登録内容を確認・修正して、登録ボタンを押してください。');return;
    }
    const query=/^(明日|今週|来週).*?(お務め|予定)|^\d{4}(?:-|年).*?(お務め|予定)|^期限(?:超過|が近い)|お務めのない勤務日|コマンド|の現場のお務め|の現場の天気|の現場の予定|空き時間候補/.test(weatherCommand);
    const change=/^.+?(?:のお務め)?を(?:完了|進行中|未着手|未完了)(?:にする|に戻す|にして|に戻して)?[。！!]?$/.test(weatherCommand);
    if(query||change){void extraVoiceQuery(weatherCommand);return;}
    if (/^(今週の|週間の?)(天気|空模様)/.test(weatherCommand)) {
        void WeatherReport.play(true, reportVoice);
    } else if (/^(今日の(天気|空模様)|天気予報を教えて)/.test(weatherCommand)) {
        void WeatherReport.play(false, reportVoice);
    } else if (/進捗/.test(transcript)) {
        const text = readProgress.dataset.speechText;
        reportVoice(text);
        JapaneseSpeech.play(progressFacts, reportVoice, { context: "progress" });
    } else if (/予定|今日のタスク|本日のお務め/.test(transcript)) {
        const text = SpeechText.render(todayFacts, "today", null, "standard");
        reportVoice(text);
        JapaneseSpeech.play(todayFacts, reportVoice, { context: "today" });
    } else {
        recognizedTask = transcript.replace(/^(タスクを登録|タスク登録|登録して)\s*/, "").trim();
        if (!recognizedTask) {
            reportVoice("登録するお務めの名前を話してください。");
            return;
        }
        voiceText.value = recognizedTask;
        voiceConfirm.hidden = false;
        voiceText.focus();
        reportVoice("登録内容を確認し、登録ボタンを押してください。");
    }
}

function recognitionError(error) {
    switch (error) {
        case "not-allowed":
        case "service-not-allowed":
            return "マイクまたは音声認識の使用が許可されていません。ブラウザーと端末の設定を確認してください。";
        case "audio-capture":
            return "マイクを利用できません。端末のマイク設定を確認してください。";
        case "no-speech":
            return "音声が聞き取れませんでした。もう一度話してください。";
        case "network":
            return "音声認識サービスに接続できませんでした。通信状況を確認してください。";
        case "aborted":
            return "音声操作を停止しました。";
        default:
            return "音声を認識できませんでした。もう一度お試しください。";
    }
}

voiceStart.addEventListener("click", () => {
    if (activeRecognition) {
        voiceStart.disabled = true;
        reportVoice("音声操作を終了しています…");
        try {
            activeRecognition.stop();
        } catch {
            voiceStart.disabled = false;
            reportVoice("音声操作を停止できませんでした。認識が終了するまでお待ちください。");
        }
        return;
    }
    if (!window.isSecureContext) {
        reportVoice("マイクを使うには、この画面をHTTPSまたはこの端末のlocalhostで開いてください。");
        return;
    }
    if (!Recognition) {
        reportVoice("このブラウザーは音声認識に対応していません。");
        return;
    }

    WeatherReport.stop();
    if (voiceUpdatedTodo) voiceUpdatedTodo.hidden = true;
    voiceQueryGeneration++;clearVoicePlan();
    recognizedTask = "";
    voiceText.value = "";
    voiceConfirm.hidden = true;
    let recognition;
    let handled = false;
    function finish() {
        if (activeRecognition !== recognition) return;
        activeRecognition = null;
        voiceStart.textContent = "音声操作を開始";
        voiceStart.disabled = voiceSave.disabled;
    }
    try {
        recognition = new Recognition();
        recognition.lang = "ja-JP";
        recognition.interimResults = false;
        recognition.continuous = false;
        recognition.onresult = event => {
            if (activeRecognition !== recognition) return;
            handled = true;
            applyTranscript(event.results[event.resultIndex ?? 0][0].transcript.trim());
        };
        recognition.onnomatch = () => {
            if (activeRecognition !== recognition) return;
            handled = true;
            speakVoiceFeedback(recognitionError("no-speech"));
        };
        recognition.onerror = event => {
            if (activeRecognition !== recognition) return;
            handled = true;
            reportVoice(recognitionError(event.error));
        };
        recognition.onend = () => {
            if (activeRecognition !== recognition) return;
            if (!handled) reportVoice("音声操作を終了しました。");
            finish();
        };
        activeRecognition = recognition;
        voiceStart.textContent = "音声操作を停止";
        reportVoice("聞き取っています…");
        recognition.start();
    } catch (error) {
        finish();
        reportVoice(error.name === "NotAllowedError" ? recognitionError("not-allowed")
            : "音声認識を開始できませんでした。マイクの許可とブラウザー設定を確認してください。");
    }
});

document.getElementById("read-today").addEventListener("click", () => {
    WeatherReport.stop();
    JapaneseSpeech.play(todayFacts, reportVoice, { context: "today" });
});
readProgress.addEventListener("click", () => {
    WeatherReport.stop();
    JapaneseSpeech.play(progressFacts, reportVoice, { context: "progress" });
});
document.getElementById("stop-reading").addEventListener("click", WeatherReport.stop);
voiceSave.addEventListener("click", async () => {
    if (voiceSave.disabled) return;
    recognizedTask = voiceText.value.trim();
    if (!recognizedTask || recognizedTask.length > 255) {
        reportVoice("お務め名は1〜255文字で入力してください。");
        return;
    }
    voiceSave.disabled = true;
    voiceStart.disabled = true;
    const submittedName = recognizedTask;
    try {
        const response = await fetch("/api/todos", {
            method: "POST", headers: SharedState.csrfHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify({ taskName: submittedName, daily: false })
        });
        if (response.ok) {
            const suggestion = document.querySelector(".template-suggestion");
            const offeredId = response.headers.get("X-Template-Suggestion");
            if (suggestion && offeredId) {
                suggestion.querySelector("strong").textContent = submittedName;
                suggestion.elements.todoId.value = offeredId;
                suggestion.elements.templateName.value = submittedName.length <= 100 ? submittedName : "";
                suggestion.hidden = false;
            }
            recognizedTask = "";
            voiceText.value = "";
            voiceConfirm.hidden = true;
            speakVoiceFeedback("お務めを登録しました。");
        } else if (response.status === 403) {
            reportVoice("この画面ではお務めを保存できません。");
        } else {
            reportVoice("お務めを登録できませんでした。");
        }
    } catch {
        reportVoice("サーバーに接続できず、お務めを登録できませんでした。");
    } finally {
        voiceSave.disabled = false;
        voiceStart.disabled = false;
        if (voiceConfirm.hidden && document.activeElement === document.body) voiceStart.focus({preventScroll: true});
    }
});
