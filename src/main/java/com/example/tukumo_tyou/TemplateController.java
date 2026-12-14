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
    private final TemplateService service;
    public TemplateController(TemplateService service) { this.service = service; }
    @GetMapping("/templates") public String list(Model model) { model.addAttribute("templates", service.findAll()); return "templates"; }
    @GetMapping("/templates/new") public String create(Model model) {
        model.addAttribute("templateId", "");
        model.addAttribute("templateName", "");
        model.addAttribute("templateItems", List.of(new TodoTemplate.Item("", false)));
        return "template-edit";
    }
    @GetMapping("/templates/{id}/edit") public String edit(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        TodoTemplate value = service.find(id); if (value == null) { redirect.addFlashAttribute("message", "雛形がありません。"); return "redirect:/templates"; }
        model.addAttribute("templateId", id); model.addAttribute("templateName", value.getTemplateName());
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
        model.addAttribute("templateName", source.getTemplateName());
        model.addAttribute("templateItems", source.getItems());
        model.addAttribute("duplicating", true);
        return "template-edit";
    }
    @PostMapping("/templates/save") public String save(@RequestParam(required=false) Long id, @RequestParam String name,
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
        if (!service.saveFromForm(new TodoTemplate(id, name.trim(), values), editRevision)) {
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
    @PostMapping("/templates/{id}/add") public String add(@PathVariable Long id, AppSettings settings, RedirectAttributes redirect) { service.addTodos(id,settings); redirect.addFlashAttribute("message", "雛形のお務めをお務め帖に追加しました。日付は未設定です。"); return "redirect:/todos"; }
}
