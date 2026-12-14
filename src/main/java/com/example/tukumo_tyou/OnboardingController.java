package com.example.tukumo_tyou;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Profile("!portfolio")
public class OnboardingController {
    private final AppSettingsService settings;
    public OnboardingController(AppSettingsService settings){this.settings=settings;}
    @PostMapping("/onboarding/companion")
    String choose(@RequestParam String companionCode,@RequestParam String revision,RedirectAttributes redirect){
        if(Companion.find(companionCode)==null&&!AppSettingsService.SEALED_COMPANION_CODE.equals(companionCode)){
            redirect.addFlashAttribute("message","相棒4体または封印から選択してください。");return "redirect:/";
        }
        var loaded=settings.load();var current=loaded.settings();
        if(!loaded.available()||current.companionCode()!=null){redirect.addFlashAttribute("message","設定が更新されています。しつらえで確認してください。");return "redirect:/";}
        var chosen=new AppSettings(current.progressMode(),current.displayMode(),current.brightnessMode(),current.backgroundKey(),companionCode,current.themeColor(),current.workdayMask(),current.holidaysOff());
        if(!settings.saveShared(chosen,loaded.buttonStyle(),loaded,revision,null,false))redirect.addFlashAttribute("message","別端末で設定が更新されました。選び直してください。");
        else redirect.addFlashAttribute("message","相棒の設定を保存しました。後からしつらえで変更できます。");
        return "redirect:/";
    }
}
