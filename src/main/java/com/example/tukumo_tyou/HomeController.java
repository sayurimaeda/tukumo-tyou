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
    @org.springframework.beans.factory.annotation.Autowired private TemplateSuggestions suggestions;
    private final com.example.tukumo_tyou.api.HolidayClient holidayClient;
    @org.springframework.beans.factory.annotation.Autowired
    private OperationJournal operationJournal;
    @org.springframework.beans.factory.annotation.Autowired
    private RepeatService repeatService;
    @org.springframework.beans.factory.annotation.Autowired
    private jakarta.servlet.http.HttpServletRequest featureRequest;
    @org.springframework.beans.factory.annotation.Autowired private SchedulingService scheduling;
    public HomeController(TodoService todoService, com.example.tukumo_tyou.api.HolidayClient holidayClient) {
        this.todoService = todoService;
        this.holidayClient = holidayClient;
    }

    @GetMapping("/")
    public String home(Model model, @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        List<Todo> allTodos = todoService.search("", "asc");
        boolean holiday = false;
        if (appSettings.holidaysOff() && appSettings.worksOn(today)&&!appSettings.dayOverrides().containsKey(today.toString())) {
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
                        || today.equals(todo.getDueDate())||todo.occursOn(today))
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
        model.addAttribute("onboardingCompanions",Companion.OPTIONS);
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
    private record SpeechTask(String taskName, boolean daily, String dueDate,String startsAt,String endsAt) {
        static SpeechTask from(Todo task) {
            return new SpeechTask(task.getTaskName(), Boolean.TRUE.equals(task.getDaily()),
                    task.getDueDate() == null ? null : task.getDueDate().toString(),task.getStartsAt()==null?null:task.getStartsAt().toString(),task.getEndsAt()==null?null:task.getEndsAt().toString());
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
        var filters = TodoService.Filters.from(featureRequest);
        model.addAttribute("filters", filters);
        TodoService.TodoPage result = todoService.searchPage(query.keyword(), query.order(), query.status(), query.today(), page, filters);
        String focusTodo = featureRequest == null ? null : featureRequest.getParameter("focusTodo");
        if (focusTodo != null && focusTodo.matches("[0-9]{1,20}")) {
            boolean visible = result.todos().stream().anyMatch(todo -> focusTodo.equals(todo.getTodoId().toString()));
            if (!visible && result.totalPages() > 1) {
                List<Todo> matches = todoService.searchForExport(query, filters);
                for (int i = 0; i < matches.size(); i++) {
                    if (focusTodo.equals(matches.get(i).getTodoId().toString())) {
                        result = todoService.searchPage(query.keyword(), query.order(), query.status(), query.today(), i / 10 + 1, filters);
                        visible = result.todos().stream().anyMatch(todo -> focusTodo.equals(todo.getTodoId().toString()));
                        break;
                    }
                }
            }
            model.addAttribute("focusTodo", focusTodo);
            model.addAttribute("focusTodoVisible", visible);
        }
        if (suggestions != null && !model.containsAttribute("suggestedId")) {
            Todo offer = suggestions.pending();
            if (offer != null) {
                model.addAttribute("suggestedId",offer.getTodoId().toString());
                model.addAttribute("suggestedName",offer.getTaskName().strip());
                model.addAttribute("suggestedGenre",offer.getGenreId());
            }
        }
        model.addAttribute("filter", query.status());
        model.addAttribute("todos", result.todos());
        if(operationJournal!=null){
            var historyKinds=List.of("CREATE","EDIT","PROGRESS","DUE","PIN","TRASH","RESTORE","UNDO");
            model.addAttribute("historyKinds",historyKinds);
            model.addAttribute("historyLabels",historyKinds.stream().collect(java.util.stream.Collectors.toMap(k->k,OperationJournal::label)));
            try{String kind=featureRequest.getParameter("historyKind"),from=featureRequest.getParameter("historyFrom"),to=featureRequest.getParameter("historyTo");
                model.addAttribute("historyKind",kind);model.addAttribute("historyFrom",from);model.addAttribute("historyTo",to);
                model.addAttribute("operationHistory",operationJournal.recent(kind,from==null||from.isBlank()?null:LocalDate.parse(from),to==null||to.isBlank()?null:LocalDate.parse(to)));
            }catch(IllegalArgumentException|java.time.DateTimeException ex){model.addAttribute("operationHistory",List.of());model.addAttribute("historyError","履歴の種類・日付範囲を確認してください。");}
        }
        if(repeatService!=null)model.addAttribute("repeatRules",repeatService.rules());
        model.addAttribute("newRepeatRule",new RepeatService.Rule(0,"","","WEEK",2,1,LocalDate.now(ZoneId.of("Asia/Tokyo")),null,true));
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
        preserveFilters(redirect);
        redirect.addAttribute("focusTodo", id);
        return "redirect:/todos#todo-focus";
    }

    @GetMapping("/todos/{id}/delete")
    public String confirmDelete(@PathVariable BigInteger id,
                                @RequestParam(value = "keyword", required = false) String keyword,
                                @RequestParam(value = "order", required = false) String order,
                        @RequestParam(required = false) String status,
                                @RequestParam(defaultValue = "1") int page,
                                @ModelAttribute(value = "appSettings", binding = false) AppSettings settings, Model model, RedirectAttributes redirectAttributes) {
        keyword = keyword == null ? "" : keyword;
        order = normalizeOrder(order);
        Todo todo = todoService.findById(id);
        if (todo == null) {
            redirectAttributes.addFlashAttribute("message", "見つかりませんでした");
            redirectAttributes.addAttribute("keyword", keyword);
            redirectAttributes.addAttribute("order", order);
            redirectAttributes.addAttribute("status", status);
        redirectAttributes.addAttribute("page", page);
            preserveFilters(redirectAttributes);
            return "redirect:/todos#todo-list";
        }
        model.addAttribute("deleteTarget", todo);
        return todos(keyword, order, status, page, settings, model);
    }

    @PostMapping("/todos/{id}/delete")
    public String moveTodoToTrash(@PathVariable BigInteger id,
                                  @RequestParam(value = "keyword", required = false) String keyword,
                                  @RequestParam(value = "order", required = false) String order,
                        @RequestParam(required = false) String status,
                                  @RequestParam(defaultValue = "1") int page,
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
        redirectAttributes.addAttribute("page", page);
        preserveFilters(redirectAttributes);
        return "redirect:/todos#todo-list";
    }

    private void preserveFilters(RedirectAttributes redirect) {
        var f = TodoService.Filters.from(featureRequest);
        if (!f.genre().isEmpty()) redirect.addAttribute("genre",f.genre());
        if (!f.site().isEmpty()) redirect.addAttribute("site",f.site());
        if (!f.frequency().isEmpty()) redirect.addAttribute("frequency",f.frequency());
    }

    private void checkGenre(Todo todo, BindingResult errors, Model model) {
        String id=todo.getGenreId();
        if (id!=null && !id.isBlank() && (!(model.getAttribute("genres") instanceof java.util.Map<?,?> choices)
                || !choices.containsKey(id))) errors.rejectValue("genreId","genre","ジャンルを選び直してください。");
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
        checkGenre(todo,bindingResult,model);
        if (bindingResult.hasErrors()) {
            model.addAttribute("todo", todo);
            model.addAttribute("confirming", false);
            return "edit";
        }
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", true);
        addScheduleConfirmation(todo,model);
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
        checkGenre(todo,bindingResult,model);
        if (bindingResult.hasErrors()) {
            model.addAttribute("confirming", false);
            return "edit";
        }
        int updatedRows;
        try{updatedRows=todoService.updateScheduled(todo,editRevision,appSettings,"true".equals(featureRequest.getParameter("acknowledgeOverlap")),featureRequest.getParameter("overlapRevision"));}
        catch(SchedulingService.ConfirmationRequired ex){response.setStatus(409);model.addAttribute("confirming",true);model.addAttribute("scheduleError",ex.getMessage());addScheduleConfirmation(todo,model);return "edit";}
        catch (org.springframework.dao.DataAccessException ex) {
            return saveError("edit", model, response);
        }
        if (updatedRows == TodoService.STALE) {
            response.setStatus(409);
            model.addAttribute("editConflict", true);
            model.addAttribute("confirming", false);
            return "edit";
        }
        if (updatedRows == 0) {
            return saveError("edit", model, response);
        }
        redirectAttributes.addFlashAttribute("message", "保存しました");
        return returnAfterEdit(id, redirectAttributes);
    }

    private String returnAfterEdit(BigInteger id, RedirectAttributes redirect) {
        if ("true".equals(featureRequest.getParameter("fromCalendar"))) {
            String view = featureRequest.getParameter("calendarView");
            try {
                LocalDate from = LocalDate.parse(featureRequest.getParameter("calendarFrom"));
                LocalDate focus = LocalDate.parse(featureRequest.getParameter("calendarFocus"));
                LocalDate to = "month".equals(view) ? java.time.YearMonth.from(from).atEndOfMonth()
                        : "time-day".equals(view) ? from : from.plusDays(6);
                if (!focus.isBefore(from) && !focus.isAfter(to)) {
                    if ("month".equals(view)) {
                        redirect.addAttribute("year", from.getYear());
                        redirect.addAttribute("month", from.getMonthValue());
                    } else if (List.of("week", "time-week", "time-day").contains(view)) {
                        redirect.addAttribute("view", view);
                        redirect.addAttribute("date", from);
                    } else {
                        return "redirect:/todos";
                    }
                    redirect.addFlashAttribute("calendarResultDay", focus.toString());
                    return "redirect:/calendar#calendar-day-" + focus;
                }
            } catch (java.time.DateTimeException | NullPointerException ignored) {
                // Follow the existing fallback for a missing or invalid context.
            }
            return "redirect:/todos";
        }
        if (!"true".equals(featureRequest.getParameter("fromList"))) return "redirect:/todos";
        for (String key : List.of("keyword", "status", "order", "page")) {
            String value = featureRequest.getParameter(key);
            if (value != null && (!"page".equals(key) || value.matches("[0-9]{1,9}"))) {
                redirect.addAttribute(key, value);
            }
        }
        preserveFilters(redirect);
        redirect.addAttribute("focusTodo", id);
        return "redirect:/todos#todo-focus";
    }
    @PostMapping("/todos")
    public String saveTodo(@Valid @ModelAttribute Todo todo,BindingResult bindingResult, RedirectAttributes redirectAttributes,Model model,jakarta.servlet.http.HttpServletResponse response,
                           @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        checkGenre(todo,bindingResult,model);
        if(bindingResult.hasErrors()){response.setStatus(400);model.addAttribute("confirming",false);return "create";}
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        todo.setProgressStatus(appSettings.initialProgress());
        String ticket = featureRequest.getParameter("createTicket");
        if (ticket != null && !takeCreateTicket(ticket)) {
            response.setStatus(409);
            model.addAttribute("confirming", false);
            model.addAttribute("saveError", "この確認からは登録できません。登録済みか確認してから、必要な場合だけやり直してください。");
            return "create";
        }
        try {
            if (todoService.createScheduled(todo, "true".equals(featureRequest.getParameter("acknowledgeOverlap")),
                    featureRequest.getParameter("overlapRevision")) == 0) {
                return saveError("create", model, response);
            }
        } catch (SchedulingService.ConfirmationRequired ex) {
            response.setStatus(409);
            model.addAttribute("confirming", true);
            model.addAttribute("scheduleError", ex.getMessage());
            addScheduleConfirmation(todo, model);
            issueCreateTicket(model);
            return "create";
        } catch (org.springframework.dao.DataAccessException ex) {
            return saveError("create", model, response);
        }
        if (suggestions.registered(todo)) {
            redirectAttributes.addFlashAttribute("suggestedId", todo.getTodoId().toString());
            redirectAttributes.addFlashAttribute("suggestedGenre",todo.getGenreId());
            redirectAttributes.addFlashAttribute("suggestedName", todo.getTaskName().strip());
        }
        redirectAttributes.addFlashAttribute("message", "登録しました");
        if ("true".equals(featureRequest.getParameter("fromCalendar"))) {
            return returnAfterEdit(todo.getTodoId(), redirectAttributes);
        }
        return "redirect:/todos";
    }

    private static String saveError(String view, Model model, jakarta.servlet.http.HttpServletResponse response) {
        response.setStatus(409);
        model.addAttribute("confirming", false);
        model.addAttribute("saveError", "保存できませんでした。入力内容はそのままです。お務め帖で登録状況を確認してください。");
        return view;
    }

    private void issueCreateTicket(Model model) {
        var session = featureRequest.getSession();
        String ticket = java.util.UUID.randomUUID().toString();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            var tickets = createTickets(session);
            if (tickets.size() >= 20) tickets.remove(0);
            tickets.add(ticket);
            session.setAttribute("todoCreateTickets", tickets);
        }
        model.addAttribute("createTicket", ticket);
    }

    private boolean takeCreateTicket(String ticket) {
        var session = featureRequest.getSession(false);
        if (session == null) return false;
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            var tickets = createTickets(session);
            boolean present = tickets.remove(ticket);
            session.setAttribute("todoCreateTickets", tickets);
            return present;
        }
    }

    private static java.util.ArrayList<String> createTickets(jakarta.servlet.http.HttpSession session) {
        var tickets = new java.util.ArrayList<String>();
        if (session.getAttribute("todoCreateTickets") instanceof List<?> previous) {
            for (Object value : previous) if (value instanceof String ticket) tickets.add(ticket);
        }
        return tickets;
    }

    @PostMapping("/templates/suggestion")
    String answerSuggestion(@RequestParam BigInteger todoId, @RequestParam String decision,
                            @RequestParam(defaultValue = "") String templateName, RedirectAttributes redirect) {
        redirect.addFlashAttribute("message", suggestions.respond(todoId, decision, templateName));
        return "redirect:/todos";
    }

    @GetMapping("/todos/new")
    public String createForm(Model model,
                             @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings,
                             @RequestParam(value = "scheduledDate", required = false) LocalDate scheduledDate) {
        Todo todo = new Todo();
        todo.setDaily(false);
        todo.setScheduledDate(scheduledDate);
        todo.setProgressStatus(appSettings.initialProgress());
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "create";
    }

    @GetMapping("/todos/{id}/duplicate")
    public String duplicate(@PathVariable BigInteger id, Model model, RedirectAttributes redirect,
                            @ModelAttribute(value = "appSettings", binding = false) AppSettings settings) {
        Todo source = todoService.findById(id);
        if (source == null) {
            redirect.addFlashAttribute("message", "複製するお務めが見つかりませんでした。");
            return "redirect:/todos";
        }
        Todo draft = new Todo();
        draft.setTaskName(source.getTaskName());
        draft.setDetailMemo(source.getDetailMemo());
        draft.setGenreId(source.getGenreId());
        if (source.getWorkEnd()!=null) { draft.setScheduledDate(source.getScheduledDate()); draft.setWorkEnd(source.getWorkEnd()); }
        draft.setStartsAt(source.getStartsAt());draft.setEndsAt(source.getEndsAt());
        draft.setDueDate(source.getDueDate());
        draft.setDaily(source.getDaily());
        draft.setProgressStatus(settings.initialProgress());
        model.addAttribute("todo", draft);
        model.addAttribute("confirming", false);
        model.addAttribute("duplicating", true);
        return "create";
    }

    @PostMapping("/todos/confirm")
    public String confirmCreate(@Valid @ModelAttribute Todo todo, BindingResult bindingResult, Model model,
                                @ModelAttribute(value = "appSettings", binding = false) AppSettings appSettings) {
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        checkGenre(todo,bindingResult,model);
        if (bindingResult.hasErrors()) {
            model.addAttribute("todo", todo);
            model.addAttribute("confirming", false);
            return "create";
        }
        todo.setProgressStatus(appSettings.initialProgress());
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", true);
        addScheduleConfirmation(todo,model);
        issueCreateTicket(model);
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
    private void addScheduleConfirmation(Todo todo,Model model){if(scheduling!=null){var conflicts=scheduling.conflicts(todo);model.addAttribute("scheduleConflicts",conflicts);model.addAttribute("overlapRevision",scheduling.revision(todo,conflicts));}}
}
