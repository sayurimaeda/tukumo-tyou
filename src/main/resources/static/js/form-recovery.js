(() => {
    const feedback = document.querySelector("[data-form-feedback]");
    feedback?.focus();
    document.querySelectorAll("[data-form-feedback] a[href^='#']").forEach(link => {
        const input = document.getElementById(link.hash.slice(1));
        if (!input) return;
        input.setAttribute("aria-invalid", "true");
        link.addEventListener("click", event => {
            event.preventDefault();
            input.focus();
        });
    });

    document.querySelectorAll("[data-submit-once]").forEach(form => {
        let sending = false;
        form.addEventListener("submit", event => {
            if (sending) event.preventDefault();
            else sending = true;
        });
        window.addEventListener("pageshow", () => { sending = false; });
    });
})();
