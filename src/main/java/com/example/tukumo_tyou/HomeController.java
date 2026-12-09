package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class HomeController {

    private static final DateTimeFormatter HOME_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy年M月d日（E）", Locale.JAPANESE);
    private static final DateTimeFormatter SPOKEN_DUE_DATE = DateTimeFormatter.ofPattern("M月d日");
    private static final DateTimeFormatter SPOKEN_DUE_DATE_WITH_YEAR =
            DateTimeFormatter.ofPattern("yyyy年M月d日");

    private final TodoService todoService;
    private final com.example.tukumo_tyou.api.HolidayClient holidayClient;
    public HomeController(TodoService todoService, com.example.tukumo_tyou.api.HolidayClient holidayClient) {
        this.todoService = todoService;
        this.holidayClient = holidayClient;
    }

    @GetMapping("/")
    public String home(Model model, @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        List<Todo> allTodos = todoService.search("", "asc");
        boolean holiday = false;
        if (appSettings.holidaysOff() && appSettings.worksOn(today)) {
            try {
                holiday = holidayClient.getHolidays(today, today).containsKey(today.toString());
            } catch (org.springframework.web.client.RestClientException ignored) {
                // Match calendar and notifications: retain weekday behavior if holidays are unavailable.
            }
        }
        boolean working = appSettings.worksOn(today, holiday);
        List<Todo> todayTodos = allTodos.stream()
                .filter(todo -> (Boolean.TRUE.equals(todo.getDaily()) && working)
                        || today.equals(todo.getScheduledDate())
                        || today.equals(todo.getDueDate()))
                .toList();
        long completedCount = todayTodos.stream()
                .filter(todo -> "COMPLETED".equals(todo.getProgressStatus()))
                .count();
        long inProgressCount = todayTodos.stream()
                .filter(todo -> "IN_PROGRESS".equals(appSettings.visibleProgress(todo.getProgressStatus())))
                .count();
        List<Todo> overdue = allTodos.stream()
                .filter(todo -> appSettings.matchesFilter(todo, "OVERDUE", today))
                .toList();

        model.addAttribute("today", today);
        model.addAttribute("todayLabel", today.format(HOME_DATE_FORMAT));
        model.addAttribute("todayTodos", todayTodos);
        model.addAttribute("todayTotal", todayTodos.size());
        model.addAttribute("completedCount", completedCount);
        model.addAttribute("overdueCount", overdue.size());
        model.addAttribute("inProgressCount", inProgressCount);
        model.addAttribute("incompleteCount", todayTodos.size() - completedCount);
        model.addAttribute("progressSpeech", progressSpeech(
                appSettings, today, todayTodos.size(), completedCount, inProgressCount, overdue));
        model.addAttribute("speechFacts", SharedPreferences.json(new SpeechFacts(
                today.toString(), todayTodos.size(), completedCount, inProgressCount, appSettings.isTwoStep(),
                todayTodos.stream().map(SpeechTask::from).toList(), overdue.stream().map(SpeechTask::from).toList())));
        model.addAttribute("progressPercent", todayTodos.isEmpty()
                ? 0 : Math.round(completedCount * 100.0 / todayTodos.size()));
        return "index";
    }

    private record SpeechFacts(String today, int total, long completed, long inProgress, boolean twoStep,
                               List<SpeechTask> tasks, List<SpeechTask> overdue) {}
    private record SpeechTask(String taskName, boolean daily, String dueDate) {
        static SpeechTask from(Todo task) {
            return new SpeechTask(task.getTaskName(), Boolean.TRUE.equals(task.getDaily()),
                    task.getDueDate() == null ? null : task.getDueDate().toString());
        }
    }

    private static String progressSpeech(AppSettings settings, LocalDate today, int total,
                                         long completed, long inProgress, List<Todo> overdue) {
        StringBuilder text = new StringBuilder("本日のお務めは").append(total).append("件です。")
                .append("完了が").append(completed).append("件、");
        if (settings.isTwoStep()) {
            text.append("未完了が").append(total - completed).append("件です。");
        } else {
            text.append("進行中が").append(inProgress).append("件、未着手が")
                    .append(total - completed - inProgress).append("件です。");
        }
        if (overdue.isEmpty()) {
            return text.append("期限を過ぎているお務めはありません。").toString();
        }
        text.append("期限を過ぎているお務めが").append(overdue.size()).append("件あります。");
        for (Todo todo : overdue) {
            LocalDate due = todo.getDueDate();
            DateTimeFormatter format = due.getYear() == today.getYear()
                    ? SPOKEN_DUE_DATE : SPOKEN_DUE_DATE_WITH_YEAR;
            text.append(todo.getTaskName()).append("の期限は").append(due.format(format)).append("です。");
        }
        return text.toString();
    }

    @GetMapping("/todos")
    public String todos(@RequestParam(value = "keyword", required = false) String keyword,
                        @RequestParam(value = "order", required = false) String order,
                        @RequestParam(required = false) String status,
                        @RequestParam(defaultValue = "1") int page,
                        @ModelAttribute(value = "appSettings", binding = false) AppSettings settings, Model model) {
        var query = TodoService.ListQuery.from(keyword, order, status, settings);
        TodoService.TodoPage result = todoService.searchPage(query.keyword(), query.order(), query.status(), query.today(), page);
        model.addAttribute("filter", query.status());
        model.addAttribute("todos", result.todos());
        model.addAttribute("totalCount", result.total());
        model.addAttribute("currentPage", result.page());
        model.addAttribute("totalPages", result.totalPages());
        model.addAttribute("firstItem", result.total() == 0 ? 0 : (result.page() - 1) * 10 + 1);
        model.addAttribute("lastItem", Math.min(result.total(), result.page() * 10L));
        model.addAttribute("keyword", query.keyword());
        model.addAttribute("order", query.order());
        return "todos";
    }

    @PostMapping("/todos/{id}/pin")
    public String setPinned(@PathVariable BigInteger id, @RequestParam boolean pinned,
                            @RequestParam(required = false) String keyword,
                            @RequestParam(required = false) String order,
                            @RequestParam(required = false) String status,
                            @RequestParam(defaultValue = "1") int page,
                            @ModelAttribute(value = "appSettings", binding = false) AppSettings settings,
                            RedirectAttributes redirect) {
        var query = TodoService.ListQuery.from(keyword, order, status, settings);
        todoService.setPinned(id, pinned);
        redirect.addAttribute("keyword", query.keyword());
        redirect.addAttribute("order", query.order());
        redirect.addAttribute("status", query.status());
        redirect.addAttribute("page", page);
        return "redirect:/todos";
    }

    @GetMapping("/todos/{id}/delete")
    public String confirmDelete(@PathVariable BigInteger id,
                                @RequestParam(value = "keyword", required = false) String keyword,
                                @RequestParam(value = "order", required = false) String order,
                        @RequestParam(required = false) String status,
                                @ModelAttribute(value = "appSettings", binding = false) AppSettings settings, Model model, RedirectAttributes redirectAttributes) {
        keyword = keyword == null ? "" : keyword;
        order = normalizeOrder(order);
        Todo todo = todoService.findById(id);
        if (todo == null) {
            redirectAttributes.addFlashAttribute("message", "見つかりませんでした");
            redirectAttributes.addAttribute("keyword", keyword);
            redirectAttributes.addAttribute("order", order);
            redirectAttributes.addAttribute("status", status);
            return "redirect:/todos";
        }
        model.addAttribute("deleteTarget", todo);
        return todos(keyword, order, status, 1, settings, model);
    }

    @PostMapping("/todos/{id}/delete")
    public String moveTodoToTrash(@PathVariable BigInteger id,
                                  @RequestParam(value = "keyword", required = false) String keyword,
                                  @RequestParam(value = "order", required = false) String order,
                        @RequestParam(required = false) String status,
                                  RedirectAttributes redirectAttributes) {
        keyword = keyword == null ? "" : keyword;
        order = normalizeOrder(order);
        int updatedRows = todoService.delete(id);
        if (updatedRows == 0) {
            redirectAttributes.addFlashAttribute("message", "見つかりませんでした");
        } else {
            redirectAttributes.addFlashAttribute("message", "忘れ処へ移しました。");
        }
        redirectAttributes.addAttribute("keyword", keyword);
        redirectAttributes.addAttribute("order", order);
        redirectAttributes.addAttribute("status", status);
        return "redirect:/todos";
    }

    private String normalizeOrder(String order) {
        return "desc".equalsIgnoreCase(order) ? "desc" : "asc";
    }

    @GetMapping("/todos/{id}/edit")
    public String editTodo(@PathVariable BigInteger id, Model model, RedirectAttributes redirectAttributes) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            redirectAttributes.addFlashAttribute("message", "見つかりませんでした");
            return "redirect:/todos";
        }
        model.addAttribute("editRevision", todo.editToken());
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "edit";
    }

    @PostMapping("/todos/{id}/confirm")
    public String confirmEdit(@PathVariable BigInteger id, @Valid @ModelAttribute Todo todo,
                              BindingResult bindingResult, Model model,
                              @RequestParam(required = false) String editRevision,
                              @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        todo.setTodoId(id);
        model.addAttribute("editRevision", editRevision);
        if (!appSettings.acceptsProgress(todo.getProgressStatus())) {
            bindingResult.rejectValue("progressStatus", "invalidProgress", "進捗状態を選び直してください。");
        }
        if (bindingResult.hasErrors()) {
            model.addAttribute("todo", todo);
            model.addAttribute("confirming", false);
            return "edit";
        }
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", true);
        return "edit";
    }

    @PostMapping("/todos/{id}/edit")
    public String rewriteEdit(@PathVariable BigInteger id, @ModelAttribute Todo todo, Model model,
                              @RequestParam(required = false) String editRevision) {
        todo.setTodoId(id);
        model.addAttribute("editRevision", editRevision);
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "edit";
    }

    @PostMapping("/todos/{id}")
    public String updateTodo(@PathVariable BigInteger id, @Valid @ModelAttribute Todo todo,
                             BindingResult bindingResult,
                             @RequestParam(required = false) String editRevision,
                             @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings,
                             Model model, RedirectAttributes redirectAttributes, jakarta.servlet.http.HttpServletResponse response) {
        todo.setTodoId(id);
        model.addAttribute("editRevision", editRevision);
        if (!appSettings.acceptsProgress(todo.getProgressStatus())) {
            bindingResult.rejectValue("progressStatus", "invalidProgress", "進捗状態を選び直してください。");
        }
        if (bindingResult.hasErrors()) {
            model.addAttribute("confirming", false);
            return "edit";
        }
        int updatedRows = todoService.updateFromForm(todo, editRevision, appSettings, false);
        if (updatedRows == TodoService.STALE) {
            response.setStatus(409);
            model.addAttribute("editConflict", true);
            model.addAttribute("confirming", false);
            return "edit";
        }
        if (updatedRows == 0) {
            redirectAttributes.addFlashAttribute("message", "見つかりませんでした");
            return "redirect:/todos";
        }
        redirectAttributes.addFlashAttribute("message", "保存しました");
        return "redirect:/todos";
    }

    @PostMapping("/todos")
    public String saveTodo(@ModelAttribute Todo todo, RedirectAttributes redirectAttributes,
                           @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        todo.setProgressStatus(appSettings.initialProgress());
        todoService.create(todo);
        redirectAttributes.addFlashAttribute("message", "登録しました");
        return "redirect:/todos";
    }

    @GetMapping("/todos/new")
    public String createForm(Model model,
                             @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        Todo todo = new Todo();
        todo.setDaily(false);
        todo.setProgressStatus(appSettings.initialProgress());
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "create";
    }

    @PostMapping("/todos/confirm")
    public String confirmCreate(@Valid @ModelAttribute Todo todo, BindingResult bindingResult, Model model,
                                @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        if (bindingResult.hasErrors()) {
            model.addAttribute("todo", todo);
            model.addAttribute("confirming", false);
            return "create";
        }
        todo.setProgressStatus(appSettings.initialProgress());
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", true);
        return "create";
    }

    @PostMapping("/todos/new")
    public String rewriteCreate(@ModelAttribute Todo todo, Model model) {
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        todo.setProgressStatus("NOT_STARTED");
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "create";
    }
}
