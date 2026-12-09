const menuToggle = document.querySelector(".menu-toggle");
const sidebar = menuToggle.closest(".app-sidebar");

menuToggle?.addEventListener("click", () => {
    const isOpen = menuToggle.getAttribute("aria-expanded") === "true";
    menuToggle.setAttribute("aria-expanded", String(!isOpen));
    sidebar.classList.toggle("is-menu-open", !isOpen);
});

sidebar?.addEventListener("keydown", event => {
    if (event.key === "Escape" && sidebar.classList.contains("is-menu-open") && menuToggle.offsetWidth) {
        menuToggle.click();
        menuToggle.focus();
    }
});

if (menuToggle && sidebar) {
    menuToggle.hidden = false;
    sidebar.classList.add("has-menu-toggle");
}

