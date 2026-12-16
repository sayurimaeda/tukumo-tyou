package com.example.tukumo_tyou;
import java.time.LocalDate;
import org.springframework.stereotype.Controller;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
@Controller @Profile("!portfolio")
public class WorkdayOverrideController {
    private final AppSettingsService settings;
    public WorkdayOverrideController(AppSettingsService settings){this.settings=settings;}
    @PostMapping("/settings/workday")
    String save(@RequestParam LocalDate date,@RequestParam String mode,@RequestParam String revision,RedirectAttributes redirect){try{settings.setDayOverride(date,mode,revision);redirect.addFlashAttribute("workdayMessage","日別の勤務例外を保存しました。");}catch(IllegalArgumentException ex){redirect.addFlashAttribute("workdayMessage",ex.getMessage());}return "redirect:/settings#workday-settings";}
}
