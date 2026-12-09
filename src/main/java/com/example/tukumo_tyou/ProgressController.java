package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ProgressController {
    private final TodoService todos;
    public ProgressController(TodoService todos) { this.todos = todos; }

    @GetMapping("/progress")
    public String progress(@RequestParam(required = false) String status, Model model,
                           AppSettings appSettings) {
        List<Todo> all = todos.search("", "asc");
        long completed = all.stream().filter(t -> "COMPLETED".equals(t.getProgressStatus())).count();
        long inProgress = all.stream().filter(t -> "IN_PROGRESS".equals(appSettings.visibleProgress(t.getProgressStatus()))).count();
        long notStarted = all.stream().filter(t -> !"COMPLETED".equals(t.getProgressStatus()) && !"IN_PROGRESS".equals(appSettings.visibleProgress(t.getProgressStatus()))).count();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        List<Todo> overdue = all.stream().filter(t -> appSettings.matchesFilter(t, "OVERDUE", today)).toList();
        String filter = appSettings.progressFilter(status);
        List<Todo> visible = all.stream().filter(t -> appSettings.matchesFilter(t, filter, today)).toList();
        model.addAttribute("allTodos", all); model.addAttribute("todos", visible); model.addAttribute("filter", filter);
        model.addAttribute("completedCount", completed); model.addAttribute("inProgressCount", inProgress);
        model.addAttribute("notStartedCount", notStarted); model.addAttribute("overdueTodos", overdue);
        model.addAttribute("total", all.size());
        model.addAttribute("progressPercent", all.isEmpty() ? 0 : Math.round(completed * 100.0 / all.size()));
        return "progress";
    }

    @PostMapping("/progress/status")
    public String status(@RequestParam BigInteger id, @RequestParam String status,
                         @RequestParam(required = false) String filter, @RequestParam(required = false) String editRevision,
                         AppSettings appSettings, RedirectAttributes redirect) {
        if (!appSettings.acceptsProgress(status)) {
            redirect.addFlashAttribute("message", "現在の進捗方式で選べない状態です。");
        } else {
            int updated = todos.updateProgress(id, status, editRevision);
            if (updated == TodoService.STALE) redirect.addFlashAttribute("message", "別の端末で更新されたため保存できませんでした。最新の進捗を確認してください。");
            else if (updated == 0) redirect.addFlashAttribute("message", "お務めを更新できませんでした。");
            else redirect.addFlashAttribute("message", "進捗を更新しました。");
        }
        if (filter != null) redirect.addAttribute("status", appSettings.progressFilter(filter));
        return "redirect:/progress";
    }
}
