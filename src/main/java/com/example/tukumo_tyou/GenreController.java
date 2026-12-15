package com.example.tukumo_tyou;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@ControllerAdvice(assignableTypes={HomeController.class,TemplateController.class,SettingsController.class,CalendarController.class})
@org.springframework.context.annotation.Profile("!portfolio")
public class GenreController {
    private final GenreService service;
    GenreController(GenreService service) { this.service = service; }

    @ModelAttribute
    void populate(Model model, jakarta.servlet.http.HttpServletRequest request) {
        model.addAttribute("genres",service.list());
        if (request.getRequestURI().equals("/settings")) model.addAttribute("genreImpacts",service.impacts());
    }

    @PostMapping("/settings/genres")
    String change(@RequestParam(defaultValue="") String id, @RequestParam(defaultValue="") String name,
                  @RequestParam(required=false) String color, @RequestParam(defaultValue="false") boolean useColor,
                  @RequestParam(defaultValue="false") boolean remove, @RequestParam(defaultValue="false") boolean confirm,
                  @RequestParam(defaultValue="-1") int tasks, @RequestParam(defaultValue="-1") int templates,
                  RedirectAttributes redirect) {
        String message;
        try {
            if (remove) {
                if (!confirm) throw new IllegalArgumentException("関連件数を確認してください。");
                service.unlink(id,new GenreService.Impact(tasks,templates));
                message="ジャンルを削除しました。お務めと雛形は残っています。";
            } else {
                service.save(id,name,useColor ? color : null);
                message="ジャンルを保存しました。";
            }
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            message="同じ名前のジャンルがあります。";
        } catch (IllegalArgumentException invalid) { message=invalid.getMessage(); }
        redirect.addFlashAttribute("genreMessage",message);
        return "redirect:/settings#genres";
    }
}
