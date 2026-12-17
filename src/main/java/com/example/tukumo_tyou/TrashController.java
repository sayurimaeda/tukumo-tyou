package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TrashController {
    private final TodoService todos;
    private final Clock clock;
    @Autowired public TrashController(TodoService todos, Clock clock) { this.todos = todos; this.clock = clock; }
    public TrashController(TodoService todos) { this(todos, TrashRetentionPolicy.systemClock()); }

    @GetMapping("/trash") public String trash(Model model) {
        var items = todos.findTrash();
        LocalDateTime now = LocalDateTime.now(clock);
        items.forEach(todo -> applyRetentionView(todo, now));
        model.addAttribute("todos", items);
        if (items.stream().noneMatch(todo -> todo.getTodoId().equals(model.getAttribute("trashFocus")))) {
            model.addAttribute("trashFocus", null);
        }
        return "trash";
    }

    @GetMapping("/trash/{id}") public String detail(@PathVariable BigInteger id, Model model, RedirectAttributes redirect) {
        Todo todo = todos.findTrash().stream().filter(t -> id.equals(t.getTodoId())).findFirst().orElse(null);
        if (todo == null) { redirect.addFlashAttribute("message", "忘れ処に見つかりません。"); return "redirect:/trash#trash-list"; }
        applyRetentionView(todo, LocalDateTime.now(clock));
        model.addAttribute("todo", todo); return "trash-detail";
    }

    @GetMapping("/trash/{id}/edit") public String edit(@PathVariable BigInteger id, Model model, RedirectAttributes redirect) {
        Todo todo = todos.findTrash().stream().filter(t -> id.equals(t.getTodoId())).findFirst().orElse(null);
        if (todo == null) { redirect.addFlashAttribute("message", "忘れ処に見つかりません。"); return "redirect:/trash#trash-list"; }
        model.addAttribute("editRevision", todo.editToken());
        model.addAttribute("todo", todo); model.addAttribute("confirming", false); return "trash-edit";
    }

    @PostMapping("/trash/{id}/confirm") public String confirm(@PathVariable BigInteger id, @jakarta.validation.Valid Todo todo, org.springframework.validation.BindingResult errors, Model model,
                          @RequestParam(required = false) String editRevision) {
        model.addAttribute("editRevision", editRevision);
        todo.setTodoId(id); model.addAttribute("todo", todo); model.addAttribute("confirming", !errors.hasErrors()); return "trash-edit";
    }
    @PostMapping("/trash/{id}/save") public String save(@PathVariable BigInteger id, @jakarta.validation.Valid Todo todo, org.springframework.validation.BindingResult errors, Model model,
            @RequestParam(required = false) String editRevision, RedirectAttributes redirect,
            jakarta.servlet.http.HttpServletResponse response) {
        todo.setTodoId(id);
        if(errors.hasErrors()){response.setStatus(400);model.addAttribute("editRevision",editRevision);model.addAttribute("confirming",false);return "trash-edit";}
        int updated = todos.updateFromForm(todo, editRevision, null, true);
        if (updated == TodoService.STALE) {
            response.setStatus(409);
            model.addAttribute("editRevision", editRevision);
            model.addAttribute("editConflict", true);
            model.addAttribute("todo", todo);
            model.addAttribute("confirming", false);
            return "trash-edit";
        }
        redirect.addFlashAttribute("message", updated > 0 ? "忘れ処の内容を保存しました。" : "保存できませんでした。");
        return "redirect:/trash#trash-list";
    }
    @PostMapping("/trash/{id}/restore") public String restore(@PathVariable BigInteger id, RedirectAttributes redirect) {
        BigInteger neighbor = trashNeighbor(id);
        boolean restored = todos.restore(id) > 0;
        redirect.addFlashAttribute("message", restored ? "お務めを復元しました。" : "復元できませんでした。");
        return trashReturn(restored ? neighbor : id, redirect);
    }
    @PostMapping("/trash/{id}/delete") public String delete(@PathVariable BigInteger id, RedirectAttributes redirect) {
        BigInteger neighbor = trashNeighbor(id);
        boolean deleted = todos.permanentlyDelete(id) > 0;
        redirect.addFlashAttribute("message", deleted ? "完全削除しました。" : "完全削除できませんでした。");
        return trashReturn(deleted ? neighbor : id, redirect);
    }

    private BigInteger trashNeighbor(BigInteger id) {
        var items = todos.findTrash();
        for (int i = 0; i < items.size(); i++) {
            if (id.equals(items.get(i).getTodoId())) {
                if (i + 1 < items.size()) return items.get(i + 1).getTodoId();
                if (i > 0) return items.get(i - 1).getTodoId();
                break;
            }
        }
        return null;
    }

    private void applyRetentionView(Todo todo, LocalDateTime now) {
        long remaining = TrashRetentionPolicy.daysRemaining(now, todo.getTrashExpiresAt());
        todo.setTrashDaysRemaining(remaining);
        todo.setTrashExpiryWarning(TrashRetentionPolicy.warning(remaining));
    }

    private String trashReturn(BigInteger focus, RedirectAttributes redirect) {
        if (focus != null) redirect.addFlashAttribute("trashFocus", focus);
        return "redirect:/trash#trash-list";
    }
}
