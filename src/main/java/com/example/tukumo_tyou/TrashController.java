package com.example.tukumo_tyou;

import java.math.BigInteger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TrashController {
    private final TodoService todos;
    public TrashController(TodoService todos) { this.todos = todos; }

    @GetMapping("/trash") public String trash(Model model) { model.addAttribute("todos", todos.findTrash()); return "trash"; }

    @GetMapping("/trash/{id}") public String detail(@PathVariable BigInteger id, Model model, RedirectAttributes redirect) {
        Todo todo = todos.findTrash().stream().filter(t -> id.equals(t.getTodoId())).findFirst().orElse(null);
        if (todo == null) { redirect.addFlashAttribute("message", "ゴミ箱内に見つかりません。"); return "redirect:/trash"; }
        model.addAttribute("todo", todo); return "trash-detail";
    }

    @GetMapping("/trash/{id}/edit") public String edit(@PathVariable BigInteger id, Model model, RedirectAttributes redirect) {
        Todo todo = todos.findTrash().stream().filter(t -> id.equals(t.getTodoId())).findFirst().orElse(null);
        if (todo == null) { redirect.addFlashAttribute("message", "ゴミ箱内に見つかりません。"); return "redirect:/trash"; }
        model.addAttribute("todo", todo); model.addAttribute("confirming", false); return "trash-edit";
    }

    @PostMapping("/trash/{id}/confirm") public String confirm(@PathVariable BigInteger id, Todo todo, Model model) {
        todo.setTodoId(id); model.addAttribute("todo", todo); model.addAttribute("confirming", true); return "trash-edit";
    }
    @PostMapping("/trash/{id}/save") public String save(@PathVariable BigInteger id, Todo todo, RedirectAttributes redirect) {
        todo.setTodoId(id); redirect.addFlashAttribute("message", todos.updateTrash(todo) > 0 ? "ゴミ箱内の内容を保存しました。" : "保存できませんでした。"); return "redirect:/trash";
    }
    @PostMapping("/trash/{id}/restore") public String restore(@PathVariable BigInteger id, RedirectAttributes redirect) {
        redirect.addFlashAttribute("message", todos.restore(id) > 0 ? "ToDoを復元しました。" : "復元できませんでした。"); return "redirect:/trash";
    }
    @PostMapping("/trash/{id}/delete") public String delete(@PathVariable BigInteger id, RedirectAttributes redirect) {
        redirect.addFlashAttribute("message", todos.permanentlyDelete(id) > 0 ? "完全削除しました。" : "削除できませんでした。"); return "redirect:/trash";
    }
}
