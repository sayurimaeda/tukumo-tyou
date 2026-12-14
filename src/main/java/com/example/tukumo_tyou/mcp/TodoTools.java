package com.example.tukumo_tyou.mcp;

import java.math.BigInteger;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.tukumo_tyou.Todo;
import com.example.tukumo_tyou.TodoService;
import com.example.tukumo_tyou.AppSettingsService;
import com.example.tukumo_tyou.AccountScope;
import com.example.tukumo_tyou.api.HolidayClient;
import com.example.tukumo_tyou.api.TodoDto;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
public class TodoTools {

    private final TodoService todoService;
    private final HolidayClient holidayClient;
    private final AppSettingsService settingsService;

    public TodoTools(TodoService todoService, HolidayClient holidayClient, AppSettingsService settingsService) {
        this.todoService = todoService;
        this.holidayClient = holidayClient;
        this.settingsService = settingsService;
    }

    public record WeekSummary(LocalDate from, LocalDate to, int total, Map<String, Long> byProgress,
                              long overdue) {}

    @McpTool(name = "summarize_week", description = "指定した期間のお務めの総件数、進捗状態別件数、期限超過件数を返す読み取り専用の集計。個別一覧はlist_todosを使用。両日省略時は日本時間の今週（日曜～土曜）。片日だけの省略は未定義のため拒否。")
    public WeekSummary summarizeWeek(
            @McpToolParam(description = "開始日（YYYY-MM-DD、終了日とともに省略可）", required = false) String from,
            @McpToolParam(description = "終了日（YYYY-MM-DD、開始日とともに省略可）", required = false) String to) {
        AccountScope.id();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        LocalDate start;
        LocalDate end;
        if (from == null && to == null) {
            start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
            end = start.plusDays(6);
        } else if (from == null || to == null) {
            throw new IllegalArgumentException("開始日と終了日は両方指定するか、両方省略してください");
        } else {
            try {
                start = LocalDate.parse(from);
                end = LocalDate.parse(to);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("日付はYYYY-MM-DD形式で指定してください", e);
            }
        }
        if (start.isAfter(end)) throw new IllegalArgumentException("開始日は終了日以前にしてください");
        var settings = settingsService.load().settings();
        var todos = todoService.search(null, "asc", start, end);
        Map<String, Long> byProgress = new java.util.LinkedHashMap<>();
        if (settings.isTwoStep()) byProgress.put("NOT_COMPLETED", 0L);
        else {
            byProgress.put("NOT_STARTED", 0L);
            byProgress.put("IN_PROGRESS", 0L);
        }
        byProgress.put("COMPLETED", 0L);
        long overdue = 0;
        for (Todo todo : todos) {
            String progress = settings.visibleProgress(todo.getProgressStatus());
            byProgress.merge(progress, 1L, Long::sum);
            if (settings.matchesFilter(todo, "OVERDUE", today)) overdue++;
        }
        return new WeekSummary(start, end, todos.size(), Map.copyOf(byProgress), overdue);
    }

    @McpTool(name = "list_todos", description = "やることの一覧を返す（期間で絞れる）")
    public List<TodoDto> listTodos(
            @McpToolParam(description = "タスク名で絞り込むキーワード", required = false) String keyword,
            @McpToolParam(description = "開始日（yyyy-MM-dd）", required = false) String from,
            @McpToolParam(description = "終了日（yyyy-MM-dd）", required = false) String to) {
        LocalDate fromDate = from == null || from.isEmpty() ? null : LocalDate.parse(from);
        LocalDate toDate = to == null || to.isEmpty() ? null : LocalDate.parse(to);

        return todoService.search(keyword, "asc", fromDate, toDate)
                .stream()
                .map(TodoDto::from)
                .toList();
    }

    @McpTool(name = "get_todo", description = "やることを1件返す")
    public TodoDto getTodo(
            @McpToolParam(description = "取得するToDoのID", required = true) Long id) {
        Todo todo = todoService.findById(BigInteger.valueOf(id));
        return todo == null ? null : TodoDto.from(todo);
    }

    @McpTool(name = "add_todo", description = "やることを1件足す")
    public TodoDto addTodo(
            @McpToolParam(description = "タスク名", required = true) String taskName,
            @McpToolParam(description = "期限（yyyy-MM-dd）", required = false) String dueDate,
            @McpToolParam(description = "毎日行うかどうか", required = false) Boolean daily) {
        validateTaskName(taskName);

        Todo todo = new Todo();
        todo.setTaskName(taskName);
        todo.setDueDate(parseOptionalDate(dueDate));
        todo.setDaily(daily == null ? false : daily);
        todo.setProgressStatus("NOT_STARTED");

        if (todoService.create(todo) == 0 || todo.getTodoId() == null) {
            return null;
        }
        Todo created = todoService.findById(todo.getTodoId());
        return created == null ? null : TodoDto.from(created);
    }

    @McpTool(name = "update_todo", description = "やることを1件直す（期限を変えるのもこれ）")
    public TodoDto updateTodo(
            @McpToolParam(description = "更新するToDoのID", required = true) BigInteger id,
            @McpToolParam(description = "タスク名", required = false) String taskName,
            @McpToolParam(description = "予定日（yyyy-MM-dd）", required = false) String scheduledDate,
            @McpToolParam(description = "期限（yyyy-MM-dd）", required = false) String dueDate,
            @McpToolParam(description = "毎日行うかどうか", required = false) Boolean daily,
            @McpToolParam(description = "進捗状態", required = false) String progressStatus) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            return null;
        }

        String revision = todo.editToken();
        if (taskName != null) {
            validateTaskName(taskName);
            todo.setTaskName(taskName);
        }
        LocalDate scheduledDateValue = parseOptionalDate(scheduledDate);
        if (scheduledDateValue != null) {
            todo.setScheduledDate(scheduledDateValue);
        }
        LocalDate dueDateValue = parseOptionalDate(dueDate);
        if (dueDateValue != null) {
            todo.setDueDate(dueDateValue);
        }
        if (daily != null) {
            todo.setDaily(daily);
        }
        if (progressStatus != null) {
            validateProgressStatus(progressStatus);
            todo.setProgressStatus(progressStatus);
        }

        todoService.updateRevision(todo, revision);
        Todo updated = todoService.findById(id);
        return updated == null ? null : TodoDto.from(updated);
    }

    @McpTool(name = "complete_todo", description = "やることを完了にする")
    public TodoDto completeTodo(
            @McpToolParam(description = "完了にするToDoのID", required = true) BigInteger id) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            return null;
        }

        String revision = todo.editToken();
        todo.setProgressStatus("COMPLETED");
        todoService.updateRevision(todo, revision);
        Todo updated = todoService.findById(id);
        return updated == null ? null : TodoDto.from(updated);
    }

    @McpTool(name = "delete_todo", description = "やることを1件ゴミ箱へ移動する")
    public boolean deleteTodo(
            @McpToolParam(description = "ゴミ箱へ移動するToDoのID", required = true) BigInteger id) {
        return todoService.delete(id) > 0;
    }

    @McpTool(name = "find_free_days",
            description = "期間の中で、期限のやることが無く、土日でも祝日でもない「空いている日」を返す。やることの期限を動かす先を決めるのに使う")
    public List<LocalDate> findFreeDays(
            @McpToolParam(description = "開始日（yyyy-MM-dd）", required = true) String from,
            @McpToolParam(description = "終了日（yyyy-MM-dd）", required = true) String to) {
        LocalDate fromDate = LocalDate.parse(from);
        LocalDate toDate = LocalDate.parse(to);

        List<Todo> todosInPeriod = todoService.search(null, "asc", fromDate, toDate);
        Set<LocalDate> dueDates = new HashSet<>();
        for (Todo todo : todosInPeriod) {
            if (todo.getDueDate() != null) {
                dueDates.add(todo.getDueDate());
            }
        }

        Map<String, String> holidays = holidayClient.getHolidays(fromDate, toDate);
        Set<LocalDate> holidayDates = new HashSet<>();
        for (String holidayDate : holidays.keySet()) {
            holidayDates.add(LocalDate.parse(holidayDate));
        }

        List<LocalDate> freeDays = new ArrayList<>();
        for (LocalDate date = fromDate; !date.isAfter(toDate); date = date.plusDays(1)) {
            DayOfWeek dayOfWeek = date.getDayOfWeek();
            boolean weekend = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY;
            if (!weekend && !dueDates.contains(date) && !holidayDates.contains(date)) {
                freeDays.add(date);
            }
        }
        return freeDays;
    }

    private LocalDate parseOptionalDate(String value) {
        return value == null || value.isEmpty() ? null : LocalDate.parse(value);
    }

    private void validateTaskName(String taskName) {
        if (taskName == null || taskName.isBlank()) {
            throw new IllegalArgumentException("タスク名を入力してください");
        }
        if (taskName.length() > 255) {
            throw new IllegalArgumentException("タスク名は255文字以内で入力してください");
        }
    }

    private void validateProgressStatus(String progressStatus) {
        if (!Set.of("NOT_STARTED", "IN_PROGRESS", "COMPLETED", "NOT_COMPLETED")
                .contains(progressStatus)) {
            throw new IllegalArgumentException("入力に誤りがあります");
        }
    }
}
