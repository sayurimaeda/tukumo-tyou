const SpeechText = (() => {
    const styles = {
        kappa: {
            opening: ["おーい！ 今日のお務めを伝えるぞ！", "よし、進み具合を見ていくぞ！", "おはよう！ 朝のお触れだぞ！", "おつかれ！ 夕のお触れだぞ！"],
            end: "だぞ！", empty: "はないぞ！", close: "忘れるなよ！", warning: "期限を確かめてくれよ！",
            preview: "おーい、河童だぞ！ これが試聴の声だぞ！"
        },
        "bake-tanuki": {
            opening: ["さて、本日のお務めを伝えよう。", "さて、進み具合を確かめよう。", "おはよう。朝のお触れじゃ。", "お疲れさまじゃ。夕のお触れを伝えよう。"],
            end: "じゃ。", empty: "はないのう。", close: "忘れぬようにな。", warning: "期限を確かめておくのじゃ。",
            preview: "さて、化け狸じゃ。これが試しの声じゃ。"
        },
        "old-ledger": {
            opening: ["帳面より、本日のお務めをご案内いたします。", "帳面に記された進捗をご報告いたします。", "おはようございます。朝のお触れを申し上げます。", "お疲れさまでございます。夕のお触れを申し上げます。"],
            end: "でございます。", empty: "はございません。", close: "どうぞご確認くださいませ。", warning: "期限にお気をつけくださいませ。",
            preview: "古帳面の付喪神でございます。こちらは試聴でございます。"
        },
        "patchwork-mask": {
            opening: ["おやおや、今日のお務めを見てみようかねぇ。", "さて、どこまで進んだか見てみようかい。", "おはようございます。朝のお触れを伝えるよ。", "今日もお疲れさま。夕のお触れだよ。"],
            end: "だねぇ。", empty: "はないようだねぇ。", close: "ひとつずつ進めておくれ。無理はせんようにねぇ。",
            warning: "忘れないうちに、期限を確かめておくれ。",
            noTasks: "ゆっくりお休みなさいな。", finished: "全部済んだんだねぇ。よう頑張ったねぇ。",
            preview: "おや、忘れ面・継ぎ布の妖怪だよ。ゆっくり聞いておくれ。"
        }
    };
    const standard = {
        opening: ["", "", "", ""], end: "です。", empty: "はありません。",
        close: "", warning: "期限をご確認ください。", preview: "これは、つくも帖の読み上げの試聴です。"
    };
    const sections = ["today", "progress", "morning", "evening"];
    function dateText(date, today) {
        const [year, month, day] = date.split("-");
        return (year === today?.slice(0, 4) ? "" : year + "年") + Number(month) + "月" + Number(day) + "日";
    }
    function weatherDetail(day) {
        return [
            day.weather,
            Number.isFinite(day.high) ? "最高気温は" + day.high + "度" : null,
            Number.isFinite(day.low) ? "最低気温は" + day.low + "度" : null,
            Number.isFinite(day.rain) ? "最大降水確率は" + day.rain + "パーセント" : null,
            Number.isFinite(day.wind) ? "最大風速は毎秒" + day.wind + "メートル" : null
        ].filter(Boolean).join("、");
    }
    function weatherLine(snapshot, style) {
        const humidity = Number.isFinite(snapshot.humidity) ? "、現在の推定湿度は" + snapshot.humidity + "パーセント" : "";
        return snapshot.region + "の本日の予報は、" + weatherDetail(snapshot.day) + humidity + style.end;
    }
    function render(facts, context, companion, mode) {
        const style = mode === "companion" && Object.hasOwn(styles, companion) ? styles[companion] : standard;
        if (context === "preview") return style.preview;
        if (context === "feedback") {
            const openings = {
                kappa: "よし。",
                "bake-tanuki": "さて。",
                "old-ledger": "お伝えいたします。",
                "patchwork-mask": "ほら、聞いておくれ。"
            };
            return (style === standard ? "" : openings[companion]) + facts.message;
        }
        const schedule=t=>t.startsAt&&t.endsAt?'、実施予定は'+t.startsAt.replace('T',' ')+ 'から'+t.endsAt.replace('T',' ')+'、日本時間':'';
        if(context==='query')return facts.queryTitle+'は'+facts.total+(facts.unit??'件')+style.end+(facts.tasks??[]).map(t=>t.taskName+schedule(t)+style.end).join('')+style.close;
        if (context === "weather" || context === "weather-week") {
            if (context === "weather" && facts.weather) return weatherLine(facts.weather, style);
            if (context === "weather-week" && facts.days.length) return facts.region + "の週間予報" + style.end
                + facts.days.map(day => dateText(day.date, facts.today) + "は、" + weatherDetail(day) + style.end).join("");
            if (facts.status === "unconfigured") return "現場の地域が未設定" + style.end;
            if (facts.status === "disabled") return "空模様の表示は無効" + style.end;
            return "現在、空模様は取得できない状態" + style.end;
        }
        const sentences = [style.opening[sections.indexOf(context)] ?? ""];
        if (context === "evening") {
            sentences.push("未完了のお務めは" + facts.total + "件" + style.end);
        } else {
            sentences.push("本日のお務め" + (facts.total ? "は" + facts.total + "件" + style.end : style.empty));
        }
        if (context === "progress" || context === "evening") {
            const counts = context === "progress" ? ["完了が" + facts.completed + "件"] : [];
            if (facts.twoStep) {
                if (context === "progress") counts.push("未完了が" + (facts.total - facts.completed) + "件");
            } else {
                counts.push("進行中が" + facts.inProgress + "件",
                    "未着手が" + (facts.total - (context === "progress" ? facts.completed : 0) - facts.inProgress) + "件");
            }
            if (counts.length) sentences.push(counts.join("、") + style.end);
            sentences.push("期限を過ぎているお務め" +
                (facts.overdue.length ? "は" + facts.overdue.length + "件" + style.end : style.empty));
            for (const task of facts.overdue) {
                sentences.push(task.taskName + "の期限は" + dateText(task.dueDate, facts.today) + style.end);
            }
            if (facts.overdue.length) sentences.push(style.warning);
        }
        for (const task of facts.tasks ?? []) {
            const details = [];
            if(task.startsAt&&task.endsAt)details.push('実施予定は'+task.startsAt.replace('T',' ')+'から'+task.endsAt.replace('T',' ')+'、日本時間');
            if (task.daily) details.push("毎日のお務め");
            else if (task.dueDate) details.push("期限は" + dateText(task.dueDate, facts.today));
            sentences.push(task.taskName + (details.length ? "、" + details.join("、") : "") + style.end);
        }
        if (context === "morning" && facts.weather) sentences.push(weatherLine(facts.weather, style));
        for(const extra of facts.noticeExtras??[]){
            sentences.push(extra.label+'は'+extra.count+'件'+style.end);
            for(const task of extra.tasks??[])sentences.push(task.taskName+style.end);
        }
        const close = !facts.total && context !== "evening" && !facts.overdue?.length
            ? style.noTasks : context === "progress" && facts.total > 0 && facts.completed === facts.total && !facts.overdue.length
                ? style.finished : null;
        return sentences.join("") + (close ?? style.close);
    }
    return { render };
})();
