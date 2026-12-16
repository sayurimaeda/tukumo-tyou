package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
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
                           @RequestParam(defaultValue="week") String review,
                           @RequestParam(required=false) LocalDate anchor,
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
        if (visible.stream().noneMatch(todo -> todo.getTodoId().equals(model.getAttribute("progressFocus")))) {
            model.addAttribute("progressFocus", null);
        }
        model.addAttribute("completedCount", completed); model.addAttribute("inProgressCount", inProgress);
        model.addAttribute("notStartedCount", notStarted); model.addAttribute("overdueTodos", overdue);
        model.addAttribute("total", all.size());
        model.addAttribute("progressPercent", completionPercent(completed, all.size()));
        LocalDate base=anchor==null?today:anchor;
        model.addAttribute("reviewAnchor", base);
        boolean monthly = "month".equals(review);
        LocalDate from = monthly ? base.withDayOfMonth(1)
                : base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate to = monthly ? from.plusMonths(1).minusDays(1) : from.plusDays(6);
        List<Todo> period=todos.search("","asc",from,to);
        model.addAttribute("reviewFrom",from);model.addAttribute("reviewTo",to);model.addAttribute("reviewMode",review);
        model.addAttribute("reviewTotal",period.size());
        long periodCompleted = period.stream().filter(t -> "COMPLETED".equals(t.getProgressStatus())).count();
        model.addAttribute("reviewCompleted", periodCompleted);
        model.addAttribute("reviewPercent", completionPercent(periodCompleted, period.size()));
        model.addAttribute("reviewInProgress",period.stream().filter(t->"IN_PROGRESS".equals(appSettings.visibleProgress(t.getProgressStatus()))).count());
        model.addAttribute("reviewOverdue",period.stream().filter(t->appSettings.matchesFilter(t,"OVERDUE",today)).count());
        var days=new java.util.ArrayList<CompletionDay>();
        for(LocalDate date=from;!date.isAfter(to);date=date.plusDays(1)){
            final LocalDate target=date;
            days.add(new CompletionDay(date,all.stream().filter(t->t.getCompletedAt()!=null&&t.getCompletedAt().toLocalDate().equals(target)).count()));
        }
        model.addAttribute("completionDays",days);
        return "progress";
    }
    public record CompletionDay(LocalDate date,long count) {}

    private static long completionPercent(long completed, int total) {
        return total == 0 ? 0 : Math.round(completed * 100.0 / total);
    }

    @PostMapping("/progress/status")
    public String status(@RequestParam BigInteger id, @RequestParam String status,
                         @RequestParam(required = false) String filter, @RequestParam(required = false) String editRevision,
                         @RequestParam(required = false) String review, @RequestParam(required = false) LocalDate anchor,
                         @RequestParam(required = false) LocalDate workDate, @RequestParam(required = false) String workSite,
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
        if (review != null) redirect.addAttribute("review", "month".equals(review) ? "month" : "week");
        if (anchor != null) redirect.addAttribute("anchor", anchor);
        if (workDate != null) redirect.addAttribute("workDate", workDate);
        if (workSite != null) redirect.addAttribute("workSite", workSite);
        redirect.addFlashAttribute("progressFocus", id);
        return "redirect:/progress#progress-list";
    }
}
