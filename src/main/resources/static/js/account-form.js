(() => {
    const form = document.querySelector('[data-account-form]');
    if (!form) return;
    // Clear a previous custom error before native form validation runs again.
    for (const field of [form.elements.password, form.elements.confirmation]) {
        field.addEventListener('input', () => {
            form.elements.password.setCustomValidity('');
            form.elements.confirmation.setCustomValidity('');
        });
    }
    form.addEventListener('submit', event => {
        const password = form.elements.password;
        const confirmation = form.elements.confirmation;
        const bytes = new TextEncoder().encode(password.value).length;
        const characters = Array.from(password.value).length;
        password.setCustomValidity(bytes > 72 ? '合言葉はUTF-8で72バイト以下にしてください。'
            : characters < 12 ? '合言葉は12文字以上にしてください。' : '');
        const confirmationBytes = new TextEncoder().encode(confirmation.value).length;
        const confirmationCharacters = Array.from(confirmation.value).length;
        confirmation.setCustomValidity(
            confirmationBytes > 72
                ? '合言葉はUTF-8で72バイト以下にしてください。'
                : confirmationCharacters < 12 ? '合言葉は12文字以上にしてください。'
                : confirmation.value !== password.value ? '合言葉が一致しません。' : ''
        );
        if (!form.reportValidity()) event.preventDefault();
    });
})();
