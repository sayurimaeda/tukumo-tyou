package com.example.tukumo_tyou;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TemplateController {
    @org.springframework.beans.factory.annotation.Autowired private WorkPeriod periods;
    private final TemplateService service;
    public TemplateController(TemplateService service) { this.service = service; }
    @GetMapping("/templates") public String list(Model model) { model.addAttribute("templates", service.findAll()); return "templates"; }
    @GetMapping("/templates/new") public String create(Model model) {
        model.addAttribute("templateId", "");
        model.addAttribute("templateName", "");
        model.addAttribute("draftTemplate",new TodoTemplate());
        model.addAttribute("templateItems", List.of(new TodoTemplate.Item("", false)));
        return "template-edit";
    }
    @GetMapping("/templates/{id}/edit") public String edit(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        TodoTemplate value = service.find(id); if (value == null) { redirect.addFlashAttribute("message", "雛形がありません。"); return "redirect:/templates"; }
        model.addAttribute("templateId", id); model.addAttribute("templateName", value.getTemplateName());
        model.addAttribute("draftTemplate",value);
        model.addAttribute("editRevision", value.editToken());
        model.addAttribute("templateItems", value.getItems().isEmpty()
                ? List.of(new TodoTemplate.Item("", false)) : value.getItems());
        return "template-edit";
    }
    @GetMapping("/templates/{id}/duplicate")
    public String duplicate(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        TodoTemplate source = service.find(id);
        if (source == null) {
            redirect.addFlashAttribute("message", "複製する雛形が見つかりませんでした。");
            return "redirect:/templates";
        }
        model.addAttribute("templateId", "");
        model.addAttribute("draftTemplate",source);
        model.addAttribute("templateName", source.getTemplateName());
        model.addAttribute("templateItems", source.getItems());
        model.addAttribute("duplicating", true);
        return "template-edit";
    }
    @PostMapping("/templates/save") public String save(@RequestParam(required=false) Long id, @RequestParam String name,
            @RequestParam(required=false) String genreId, @RequestParam(required=false) String detailMemo,
            @RequestParam(required=false) Integer standardDays, @RequestParam(defaultValue="CALENDAR") String dayMethod,
            @RequestParam String items, @RequestParam(required=false) String daily,
            @RequestParam(required=false) String editRevision, Model model, RedirectAttributes redirect,
            jakarta.servlet.http.HttpServletResponse response) {
        String[] lines = items.split("\\R", -1);
        String[] flags = daily == null ? new String[0] : daily.split("\\R", -1);
        List<TodoTemplate.Item> values = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String taskName = lines[i].trim();
            if (!taskName.isEmpty()) {
                values.add(new TodoTemplate.Item(taskName, i < flags.length && Boolean.parseBoolean(flags[i])));
            }
        }
        if (name.isBlank() || name.length() > 100 || values.isEmpty()
                || values.stream().anyMatch(item -> item.getTaskName().length() > 255)) {
            redirect.addFlashAttribute("message", "雛形名と255文字以内のお務めを1件以上入力してください。");
            return "redirect:/templates";
        }
        var draft = new TodoTemplate(id,name.trim(),values);
        draft.setGenreId(genreId);
        draft.setDetailMemo(detailMemo);
        draft.setStandardDays(standardDays);
        draft.setDayMethod(dayMethod);
        boolean saved;
        try { saved=service.saveFromForm(draft,editRevision); }
        catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("message",ex.getMessage());
            return "redirect:/templates";
        }
        if (!saved) {
            model.addAttribute("draftTemplate",draft);
            response.setStatus(409);
            model.addAttribute("templateId", id);
            model.addAttribute("templateName", name);
            model.addAttribute("templateItems", values);
            model.addAttribute("editRevision", editRevision);
            model.addAttribute("editConflict", true);
            return "template-edit";
        }
        redirect.addFlashAttribute("message", "雛形を保存しました。"); return "redirect:/templates";
    }
    @PostMapping("/templates/{id}/delete") public String delete(@PathVariable Long id, RedirectAttributes redirect) { service.delete(id); redirect.addFlashAttribute("message", "雛形を削除しました。"); return "redirect:/templates"; }
    @GetMapping("/templates/{id}/estimate")
    @org.springframework.web.bind.annotation.ResponseBody
    public org.springframework.http.ResponseEntity<?> estimate(@PathVariable Long id,
            @RequestParam java.time.LocalDate start, @RequestParam int days,
            @org.springframework.web.bind.annotation.ModelAttribute(value="appSettings",binding=false) AppSettings settings) {
        var template=service.find(id);
        if (template==null) return org.springframework.http.ResponseEntity.notFound().build();
        try {
            return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(periods.calculate(start,days,template.getDayMethod(),settings));
        } catch (IllegalArgumentException ex) {
            return org.springframework.http.ResponseEntity.badRequest().body(ex.getMessage());
        }
    }

    @PostMapping("/templates/{id}/add")
    public String add(@PathVariable Long id,
            @org.springframework.web.bind.annotation.ModelAttribute(value="appSettings",binding=false) AppSettings settings,
            TemplateService.Addition input, RedirectAttributes redirect) {
        try { service.addTodos(id,settings,input); }
        catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("message",ex.getMessage());
            return "redirect:/templates";
        }
        redirect.addFlashAttribute("message","雛形のお務めをお務め帖に追加しました。");
        return "redirect:/todos";
    }
}
