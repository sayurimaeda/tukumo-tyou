(() => {
    const encoder = new TextEncoder();
    const guide = document.getElementById("password-guide");
    const common = new Set(guide?.dataset.commonWords?.split(" "));
    const sequences = guide?.dataset.sequences?.split(" ") ?? [];

    function weak(value) {
        if (!value || common.has(value) || common.has(value.replace(/[0-9!@#$%&*._+?-]+$/, ""))) return true;
        const points = Array.from(value);
        const reverse = [...points].reverse().join("");
        if (sequences.some(row => row.includes(value) || row.includes(reverse))) return true;
        for (let size = 1; size <= 4 && size * 2 <= points.length; size++) {
            if (points.length % size === 0 && points.every((ch, i) => ch === points[i % size])) return true;
        }
        return false;
    }

    function problem(input, form) {
        const value = input.value;
        if (encoder.encode(value).length > 72) return "長すぎます。UTF-8で72バイト以下にしてください。";
        const remaining = 8 - Array.from(value).length;
        if (remaining > 0) return "あと" + remaining + "文字必要です。";
        // A previously registered password is verified as entered, even if now on the blocklist.
        if (input.autocomplete !== "new-password") return "";
        if (input.name === "confirmation") {
            const original = form.elements.newPassword ?? form.elements.password;
            return value === original.value ? "" : "合言葉が一致しません。もう一度確認してください。";
        }
        const candidate = value.normalize("NFKC").trim().toLowerCase();
        const username = form.elements.username?.value.trim().toLowerCase();
        if (username && candidate === username) return "ログインIDとは異なる合言葉にしてください。";
        return weak(candidate) ? "推測されやすい合言葉です。別の合言葉にしてください。" : "";
    }

    function provideControls(input) {
        const row = document.createElement("div");
        row.className = "password-entry";
        const button = document.createElement("button");
        button.type = "button";
        button.className = "password-toggle";
        button.setAttribute("aria-controls", input.id);
        const label = input.labels[0].firstChild.textContent.trim();
        button.setAttribute("aria-label", label + "を表示");
        button.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true"><path d="M2 12Q12 -3 22 12Q12 27 2 12Z"/><circle cx="12" cy="12" r="3.5"/><path class="eye-slash" d="M3 3L21 21"/></svg><span></span>';
        function reveal(shown) {
            input.type = shown ? "text" : "password";
            button.setAttribute("aria-pressed", String(shown));
            button.lastElementChild.textContent = shown ? "隠す" : "表示";
        }
        input.spellcheck = false;
        input.autocapitalize = "none";
        input.setAttribute("autocorrect", "off");
        reveal(false);
        button.addEventListener("click", () => reveal(input.type === "password"));
        input.before(row);
        row.append(input, button);
        const feedback = document.createElement("span");
        feedback.id = input.id + "-feedback";
        feedback.className = "password-feedback";
        feedback.setAttribute("role", "status");
        feedback.setAttribute("aria-atomic", "true");
        row.after(feedback);
        input.setAttribute("aria-describedby", [input.getAttribute("aria-describedby"), feedback.id].filter(Boolean).join(" "));
        return { input, feedback, hide: () => reveal(false) };
    }

    for (const form of document.querySelectorAll("form.account-form")) {
        const fields = Array.from(form.querySelectorAll('input[type="password"]'), provideControls);
        const hideAll = () => fields.forEach(field => field.hide());
        window.addEventListener("pagehide", hideAll);
        document.addEventListener("visibilitychange", () => { if (document.hidden) hideAll(); });
        function check(submitting) {
            let firstError;
            for (const { input, feedback } of fields) {
                const message = input.value || submitting ? problem(input, form) : "";
                if (feedback.textContent !== message) feedback.textContent = message;
                const invalid = Boolean(message) && (input.autocomplete === "new-password" || encoder.encode(input.value).length > 72);
                input.setAttribute("aria-invalid", String(invalid));
                if (invalid && !firstError) firstError = input;
            }
            return firstError;
        }
        form.addEventListener("input", () => check(false));
        form.addEventListener("submit", event => {
            hideAll();
            const invalid = check(true);
            if (invalid) {
                event.preventDefault();
                invalid.focus();
            }
        });
    }
})();
