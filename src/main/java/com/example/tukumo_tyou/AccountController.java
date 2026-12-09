package com.example.tukumo_tyou;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@Profile("!portfolio")
class AccountController {
    private final AccountService accounts;

    AccountController(AccountService accounts) { this.accounts = accounts; }

    @GetMapping("/login") String login() { return "login"; }

    @GetMapping("/register") String register() { return "register"; }

    @PostMapping("/register")
    String register(@RequestParam(defaultValue = "") String username,
                    @RequestParam(defaultValue = "") String displayName,
                    @RequestParam(defaultValue = "") String password,
                    @RequestParam(defaultValue = "") String confirmation, Model model) {
        String error = accounts.register(username, displayName, password, confirmation);
        if (error == null) return "redirect:/login?registered";
        model.addAttribute("registrationError", error);
        model.addAttribute("username", username.length() <= 32 ? username : "");
        model.addAttribute("displayName", displayName.length() <= 60 ? displayName : "");
        return "register";
    }
}
