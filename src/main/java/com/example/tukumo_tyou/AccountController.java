package com.example.tukumo_tyou;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.core.Authentication;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@Profile("!portfolio")
class AccountController {
    private final AccountService accounts;

    AccountController(AccountService accounts) { this.accounts = accounts; }

    @GetMapping("/login") String login() { return "login"; }

    @GetMapping("/register") String register() { return "register"; }

    @GetMapping("/account/delete")
    String confirmDeletion(HttpSession session, Model model) {
        if (!accounts.deletionAvailable()) return "redirect:/settings";
        String ticket = java.util.UUID.randomUUID().toString();
        session.setAttribute("deleteTicket", ticket);
        model.addAttribute("deleteTicket", ticket);
        model.addAttribute("profile", accounts.currentProfile());
        return "account-delete";
    }

    @PostMapping("/account/delete")
    String delete(@RequestParam(defaultValue = "") String currentPassword,
                  @RequestParam(defaultValue = "") String ticket,
                  @RequestParam(defaultValue = "") String acknowledge,
                  Authentication authentication, HttpServletRequest request, HttpServletResponse response,
                  RedirectAttributes redirect) {
        HttpSession session = request.getSession();
        Object expected = session.getAttribute("deleteTicket");
        session.removeAttribute("deleteTicket");
        if (!ticket.equals(expected) || !"delete".equals(acknowledge) || !accounts.deletionAvailable()) {
            redirect.addFlashAttribute("settingsError", "削除していません。確認画面からやり直してください。");
            return "redirect:/settings";
        }
        if (!accounts.deleteCurrent((AccountScope.Principal) authentication.getPrincipal(), currentPassword)) {
            redirect.addFlashAttribute("deletionError", "削除していません。現在の合言葉を確認してください。");
            return "redirect:/account/delete";
        }
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        new CookieClearingLogoutHandler("remember-me", "JSESSIONID").logout(request, response, authentication);
        return "redirect:/login?deleted";
    }

    @PostMapping("/register")
    String register(@RequestParam(defaultValue = "") String username,
                    @RequestParam(defaultValue = "") String affiliation,
                    @RequestParam(defaultValue = "") String displayName,
                    @RequestParam(defaultValue = "") String password,
                    @RequestParam(defaultValue = "") String confirmation, Model model) {
        String error = accounts.register(username, affiliation, displayName, password, confirmation);
        if (error == null) return "redirect:/login?registered";
        model.addAttribute("registrationError", error);
        model.addAttribute("username", username.length() <= 32 ? username : "");
        model.addAttribute("affiliation", affiliation.length() <= 120 ? affiliation : "");
        model.addAttribute("displayName", displayName.length() <= 60 ? displayName : "");
        return "register";
    }

    @PostMapping("/account/profile")
    String changeProfile(@RequestParam String affiliation, @RequestParam String displayName,
                         @RequestParam(defaultValue = "") String currentPassword, RedirectAttributes redirect) {
        String error = accounts.changeProfile(affiliation, displayName, currentPassword);
        if (error == null) redirect.addFlashAttribute("settingsMessage", "所属と呼び名を保存しました。");
        else redirect.addFlashAttribute("settingsError", error);
        redirect.addFlashAttribute("profileResult", true);
        return "redirect:/settings#profile-title";
    }

    @PostMapping("/account/password")
    String changePassword(@RequestParam(defaultValue = "") String currentPassword,
                          @RequestParam(defaultValue = "") String newPassword,
                          @RequestParam(defaultValue = "") String confirmation,
                          Authentication authentication, HttpSession session,
                          org.springframework.web.servlet.mvc.support.RedirectAttributes redirect) {
        var principal=(AccountScope.Principal)authentication.getPrincipal();
        String error=accounts.changePassword(principal.id(),currentPassword,newPassword,confirmation);
        if(error!=null){redirect.addFlashAttribute("settingsError",error);return "redirect:/settings";}
        session.invalidate();
        redirect.addFlashAttribute("settingsMessage","合言葉を変更しました。新しい合言葉で再認証してください。");
        return "redirect:/login";
    }
}

@ControllerAdvice(assignableTypes = {SettingsController.class, HomeController.class, AccountController.class})
@Profile("!portfolio")
class AccountProfileView {
    private final AccountService accounts;
    private final PasswordPolicy passwordPolicy;

    AccountProfileView(AccountService accounts, PasswordPolicy passwordPolicy) {
        this.accounts = accounts;
        this.passwordPolicy = passwordPolicy;
    }

    @ModelAttribute
    void addProfile(jakarta.servlet.http.HttpServletRequest request, Model model) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("/register".equals(path) || "/settings".equals(path)) model.addAttribute("passwordPolicy", passwordPolicy);
        if ("/settings".equals(path)) {
            model.addAttribute("accountProfile", accounts.currentProfile());
            model.addAttribute("deletionAvailable", accounts.deletionAvailable());
        }
        if ("/".equals(path)) model.addAttribute("accountDisplayName", accounts.currentProfile().displayName());
    }
}
