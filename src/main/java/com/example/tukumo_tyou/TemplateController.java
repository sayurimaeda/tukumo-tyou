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
    @GetMapping("/templates") public String list(Model model) {
        var templates = service.findAll();
        model.addAttribute("templates", templates);
        if (templates.stream().noneMatch(template -> template.getTemplateId().equals(model.getAttribute("templateFocus")))) {
            model.addAttribute("templateFocus", null);
        }
        return "templates";
    }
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
            @RequestParam(required=false) String standardDays, @RequestParam(defaultValue="CALENDAR") String dayMethod,
            @RequestParam String items, @RequestParam(required=false) String daily,
            @RequestParam(required=false) String editRevision, Model model, RedirectAttributes redirect,
            jakarta.servlet.http.HttpServletResponse response) {
        String[] lines = items.split("\\R", -1);
        String[] flags = daily == null ? new String[0] : daily.split("\\R", -1);
        List<TodoTemplate.Item> rows = new ArrayList<>();
        List<TodoTemplate.Item> values = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            boolean everyDay = i < flags.length && Boolean.parseBoolean(flags[i]);
            rows.add(new TodoTemplate.Item(lines[i], everyDay));
            String taskName = lines[i].trim();
            if (!taskName.isEmpty()) {
                values.add(new TodoTemplate.Item(taskName, everyDay));
            }
        }
        var draft = new TodoTemplate(id,name.trim(),values);
        draft.setGenreId(genreId);
        draft.setDetailMemo(detailMemo);
        draft.setDayMethod(dayMethod);
        var errors = new java.util.LinkedHashMap<String, String>();
        if (name.isBlank() || name.length() > 100) errors.put("template-name", "雛形名を1〜100文字で入力してください。");
        if (values.isEmpty() || values.stream().anyMatch(item -> item.getTaskName().length() > 255)) {
            errors.put("template-first-task", "255文字以内のお務めを1件以上入力してください。長い行も確認してください。");
        }
        try {
            Integer days = standardDays == null || standardDays.isBlank() ? null : Integer.valueOf(standardDays);
            draft.setStandardDays(days);
            if (days != null && (days < 1 || days > 3660)) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            errors.put("template-days", "標準作業日数は1〜3660の整数で入力してください。");
        }
        if (detailMemo != null && detailMemo.length() > 2000) errors.put("template-memo", "詳細メモは2000文字以内で入力してください。");
        if (!List.of("CALENDAR", "WORK").contains(dayMethod)) errors.put("template-method", "日数の計算方法を選んでください。");
        model.addAttribute("draftTemplate", draft);
        model.addAttribute("templateId", id);
        model.addAttribute("templateName", name);
        model.addAttribute("templateItems", rows);
        model.addAttribute("editRevision", editRevision);
        model.addAttribute("submittedDays", standardDays);
        if (!errors.isEmpty()) {
            response.setStatus(400);
            model.addAttribute("templateErrors", errors);
            return "template-edit";
        }
        boolean saved;
        try { saved=service.saveFromForm(draft,editRevision); }
        catch (IllegalArgumentException ex) {
            response.setStatus(400);
            model.addAttribute("saveError", "雛形を保存できませんでした。入力内容とジャンルを確認してください。");
            return "template-edit";
        } catch (org.springframework.dao.DataAccessException ex) {
            response.setStatus(409);
            model.addAttribute("saveError", "雛形を保存できませんでした。入力内容はそのままです。");
            return "template-edit";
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
        redirect.addFlashAttribute("message", "雛形を保存しました。");
        redirect.addFlashAttribute("templateFocus", draft.getTemplateId());
        return "redirect:/templates#template-list";
    }
    @PostMapping("/templates/{id}/delete") public String delete(@PathVariable Long id, RedirectAttributes redirect) { service.delete(id); redirect.addFlashAttribute("message", "雛形を削除しました。"); return "redirect:/templates#template-list"; }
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
            redirect.addFlashAttribute("templateFocus", id);
            redirect.addFlashAttribute("additionDraft", input);
            return "redirect:/templates#template-list";
        } catch (org.springframework.dao.DataAccessException ex) {
            redirect.addFlashAttribute("message", "一括追加を完了できませんでした。お務め帖を確認してからやり直してください。");
            redirect.addFlashAttribute("templateFocus", id);
            redirect.addFlashAttribute("additionDraft", input);
            return "redirect:/templates#template-list";
        }
        redirect.addFlashAttribute("message","雛形のお務めをお務め帖に追加しました。");
        return "redirect:/todos";
    }
}
