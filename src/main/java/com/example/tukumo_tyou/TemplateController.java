package com.example.tukumo_tyou;

import java.util.Arrays;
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
    @GetMapping("/templates/new") public String create(Model model) { model.addAttribute("templateId", ""); model.addAttribute("templateName", ""); model.addAttribute("itemsText", ""); model.addAttribute("dailyText", ""); return "template-edit"; }
    @GetMapping("/templates/{id}/edit") public String edit(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        TodoTemplate value = service.find(id); if (value == null) { redirect.addFlashAttribute("message", "テンプレートがありません。"); return "redirect:/templates"; }
        model.addAttribute("templateId", id); model.addAttribute("templateName", value.getTemplateName());
        model.addAttribute("itemsText", value.getItems().stream().map(TodoTemplate.Item::getTaskName).reduce((a,b)->a+"\n"+b).orElse(""));
        model.addAttribute("dailyText", value.getItems().stream().map(i->Boolean.toString(i.isDaily())).reduce((a,b)->a+"\n"+b).orElse("")); return "template-edit";
    }
    @PostMapping("/templates/save") public String save(@RequestParam(required=false) Long id, @RequestParam String name, @RequestParam String items, @RequestParam(required=false) String daily, RedirectAttributes redirect) {
        List<String> names = Arrays.stream(items.split("\\R")).map(String::trim).filter(s->!s.isEmpty()).toList();
        if (name.isBlank() || name.length()>100 || names.isEmpty() || names.stream().anyMatch(s->s.length()>255)) { redirect.addFlashAttribute("message", "テンプレート名と255文字以内のタスクを1件以上入力してください。"); return "redirect:/templates"; }
        List<String> flags = daily == null ? List.of() : Arrays.asList(daily.split("\\R", -1));
        List<TodoTemplate.Item> values = java.util.stream.IntStream.range(0,names.size()).mapToObj(i->new TodoTemplate.Item(names.get(i), i<flags.size() && Boolean.parseBoolean(flags.get(i)))).toList();
        service.save(new TodoTemplate(id, name.trim(), values)); redirect.addFlashAttribute("message", "テンプレートを保存しました。"); return "redirect:/templates";
    }
    @PostMapping("/templates/{id}/delete") public String delete(@PathVariable Long id, RedirectAttributes redirect) { service.delete(id); redirect.addFlashAttribute("message", "テンプレートを削除しました。"); return "redirect:/templates"; }
    @PostMapping("/templates/{id}/add") public String add(@PathVariable Long id, AppSettings settings, RedirectAttributes redirect) { service.addTodos(id,settings); redirect.addFlashAttribute("message", "テンプレートのタスクをToDoに追加しました。日付は未設定です。"); return "redirect:/todos"; }
}
