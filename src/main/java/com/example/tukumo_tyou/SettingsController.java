package com.example.tukumo_tyou;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class SettingsController {

    private final AppSettingsService settings;

    public SettingsController(AppSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping("/settings")
    public String show(@ModelAttribute(value = "loadedSettings", binding = false) AppSettingsService.Loaded loaded,
                       Model model) {
        model.addAttribute("draft", loaded.settings());
        model.addAttribute("draftButtonStyle", loaded.buttonStyle());
        return "settings";
    }

    @PostMapping("/settings")
    public String save(@RequestParam String progressMode, @RequestParam String displayMode,
                       @RequestParam String brightnessMode, @RequestParam String backgroundKey,
                       @RequestParam String companionCode,
                       @RequestParam(required = false) ButtonStyle buttonStyle,
                       @RequestParam(required = false) Integer[] workdays,
                       @RequestParam(defaultValue = "false") boolean holidaysOff,
                       @RequestParam(required = false) String themeColor,
                       @ModelAttribute(value = "loadedSettings", binding = false) AppSettingsService.Loaded loaded,
                       Model model, HttpServletResponse response, RedirectAttributes redirect) {
        // Missing on older forms. The current form always sends the -1 marker.
        int mask = loaded.settings().workdayMask();
        if (workdays != null) {
            mask = 0;
            for (Integer day : workdays) {
                if (day != null && day == -1) continue;
                if (day == null || day < 0 || day > 6) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.BAD_REQUEST, "曜日の値が不正です。");
                }
                mask |= 1 << day;
            }
        }
        AppSettings draft = new AppSettings(progressMode, displayMode, brightnessMode,
                emptyToNull(backgroundKey), emptyToNull(companionCode),
                themeColor == null ? loaded.settings().themeColor() : emptyToNull(themeColor), mask, holidaysOff);
        model.addAttribute("draft", draft);
        ButtonStyle selected = buttonStyle == null ? loaded.buttonStyle() : buttonStyle;
        model.addAttribute("draftButtonStyle", selected);
        if (!loaded.available()) {
            response.setStatus(503);
            model.addAttribute("settingsError", "設定を保存できませんでした。設定用データベースを確認してください。");
            return "settings";
        }
        if (!settings.valid(draft, loaded.settings())) {
            response.setStatus(400);
            model.addAttribute("settingsError", "選択内容を確認してください。");
            return "settings";
        }
        if (!loaded.canSaveButtonStyle() && selected != loaded.buttonStyle()) {
            response.setStatus(409);
            model.addAttribute("settingsError", "ボタンデザインを保存するには、データベースの更新が必要です。");
            return "settings";
        }
        try {
            settings.save(draft, selected, loaded);
        } catch (DataAccessException e) {
            response.setStatus(503);
            model.addAttribute("settingsError", "設定を保存できませんでした。時間をおいて再度お試しください。");
            return "settings";
        }
        redirect.addFlashAttribute("settingsMessage", "設定を保存しました。");
        return "redirect:/settings";
    }

    // Preserve direct callers and legacy tests that use the original form signature.
    public String save(String progressMode, String displayMode, String brightnessMode, String backgroundKey,
                       String companionCode, ButtonStyle buttonStyle, Integer[] workdays, String themeColor,
                       AppSettingsService.Loaded loaded, Model model, HttpServletResponse response,
                       RedirectAttributes redirect) {
        return save(progressMode, displayMode, brightnessMode, backgroundKey, companionCode, buttonStyle,
                workdays, loaded.settings().holidaysOff(), themeColor, loaded, model, response, redirect);
    }

    private static String emptyToNull(String value) {
        return value.isEmpty() ? null : value;
    }

    @ModelAttribute
    void addOptions(Model model) {
        model.addAttribute("backgrounds", AppSettingsService.BACKGROUNDS);
        model.addAttribute("buttonStyles", ButtonStyle.values());
        model.addAttribute("themes", AppSettingsService.THEMES);
        model.addAttribute("companions", Companion.OPTIONS);
        model.addAttribute("sealedCompanionImageUrl", AppSettingsService.SEALED_COMPANION_IMAGE_URL);
    }
}

@ControllerAdvice(assignableTypes = {HomeController.class, CalendarController.class, SettingsController.class, ProgressController.class, TrashController.class, TemplateController.class})
class PageSettings {

    private final AppSettingsService settings;

    PageSettings(AppSettingsService settings) {
        this.settings = settings;
    }

    @ModelAttribute
    void addSettings(Model model, HttpServletRequest request) {
        AppSettingsService.Loaded loaded = settings.load();
        model.addAttribute("loadedSettings", loaded);
        model.addAttribute("appSettings", loaded.settings());
        Companion companion = Companion.find(loaded.settings().companionCode());
        model.addAttribute("selectedCompanion", companion);
        String companionCode = loaded.settings().companionCode();
        boolean companionSealed = AppSettingsService.SEALED_COMPANION_CODE.equals(companionCode);
        model.addAttribute("companionSealed", companionSealed);
        model.addAttribute("sealedCompanionImageUrl", AppSettingsService.SEALED_COMPANION_IMAGE_URL);
        model.addAttribute("needsCompanionReselection", companionCode != null && !companionSealed && companion == null);
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String menuPage = path.startsWith("/todos") ? "/todos"
                : path.startsWith("/templates") ? "/templates"
                : path.startsWith("/trash") ? "/trash" : path;
        model.addAttribute("menuPage", menuPage);
        model.addAttribute("requestPage", path);
        model.addAttribute("tokyoToday", LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }
}
