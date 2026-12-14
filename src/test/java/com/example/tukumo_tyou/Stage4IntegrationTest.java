package com.example.tukumo_tyou;

import java.lang.reflect.Method;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.example.tukumo_tyou.mcp.TodoTools;
import com.example.tukumo_tyou.api.HolidayClient;
import org.junit.jupiter.api.Test;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class Stage4IntegrationTest extends ScopedRegressionTest {
    @Autowired TodoTools tools;
    @Autowired TodoService todos;
    @Autowired AppSettingsService settingsService;
    @Autowired MockMvc mvc;
    @MockitoBean HolidayClient holidays;

    @Test
    void retainsExistingToolOperationsWithinOwnerAndExcludesTrash() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        var added = tools.addTodo("MCP basic", today.toString(), false);
        assertNotNull(added);
        assertEquals("MCP basic", tools.getTodo(added.todoId().longValue()).taskName());
        assertEquals(1, tools.listTodos(null, null, null).size());
        var updated = tools.updateTodo(added.todoId(), "MCP updated", null, null, null, "IN_PROGRESS");
        assertEquals("MCP updated", updated.taskName());
        assertEquals("COMPLETED", tools.completeTodo(added.todoId()).progressStatus());
        LocalDate start = today.plusDays(14);
        LocalDate end = start.plusDays(6);
        when(holidays.getHolidays(start, end)).thenReturn(Map.of());
        assertFalse(tools.findFreeDays(start.toString(), end.toString()).isEmpty());
        assertTrue(tools.deleteTodo(added.todoId()));
        assertNull(tools.getTodo(added.todoId().longValue()));
        assertTrue(tools.listTodos(null, null, null).isEmpty());
        createAccountScope();
        assertNull(tools.getTodo(added.todoId().longValue()));
        assertFalse(tools.deleteTodo(added.todoId()));
    }

    @Test
    void summarizesProgressOverdueDailyTrashAndOwner() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        create("未着手", "NOT_STARTED", false, today, today);
        create("進行中", "IN_PROGRESS", false, today, today.minusDays(1));
        create("完了", "COMPLETED", false, today, today.minusDays(1));
        create("毎日", "NOT_STARTED", true, null, today.minusYears(1));
        Todo trashed = create("忘れ処", "NOT_STARTED", false, today, today);
        todos.delete(trashed.getTodoId());

        var result = tools.summarizeWeek(today.toString(), today.toString());
        assertEquals(4, result.total());
        assertEquals(2, result.byProgress().get("NOT_STARTED"));
        assertEquals(1, result.byProgress().get("IN_PROGRESS"));
        assertEquals(1, result.byProgress().get("COMPLETED"));
        assertEquals(1, result.overdue());

        var loaded = settingsService.load();
        var prior = loaded.settings();
        settingsService.save(new AppSettings("TWO_STEP", prior.displayMode(), prior.brightnessMode(),
                prior.backgroundKey(), prior.companionCode(), prior.themeColor(), prior.workdayMask(),
                prior.holidaysOff()), loaded.buttonStyle(), loaded);
        result = tools.summarizeWeek(today.toString(), today.toString());
        assertEquals(3, result.byProgress().get("NOT_COMPLETED"));
        assertEquals(1, result.byProgress().get("COMPLETED"));
        createAccountScope();
        assertEquals(0, tools.summarizeWeek(today.toString(), today.toString()).total());
    }

    @Test
    void defaultsToTokyoSundayWeekAndRejectsInvalidOrHalfSpecifiedDates() {
        LocalDate sunday = LocalDate.now(ZoneId.of("Asia/Tokyo"))
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        var result = tools.summarizeWeek(null, null);
        assertEquals(sunday, result.from());
        assertEquals(sunday.plusDays(6), result.to());
        assertThrows(IllegalArgumentException.class, () -> tools.summarizeWeek("2026-01-01", null));
        assertThrows(IllegalArgumentException.class, () -> tools.summarizeWeek(null, "2026-01-01"));
        assertThrows(IllegalArgumentException.class, () -> tools.summarizeWeek("2026-02-30", "2026-03-01"));
        assertThrows(IllegalArgumentException.class, () -> tools.summarizeWeek("2026-03-02", "2026-03-01"));
        var names = Arrays.stream(TodoTools.class.getDeclaredMethods()).map(m -> m.getAnnotation(McpTool.class))
                .filter(a -> a != null).map(McpTool::name).collect(Collectors.toSet());
        assertEquals(Set.of("list_todos", "get_todo", "add_todo", "update_todo", "complete_todo",
                "delete_todo", "find_free_days", "summarize_week"), names);
        Method method = Arrays.stream(TodoTools.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("summarizeWeek")).findFirst().orElseThrow();
        for (var parameter : method.getParameters()) assertFalse(parameter.getAnnotation(McpToolParam.class).required());
    }

    @Test
    void servesOnlyPublicPwaResourcesWithoutLoginAndKeepsPrivatePagesProtected() throws Exception {
        mvc.perform(get("/manifest.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("つくも帖"));
        mvc.perform(get("/sw.js")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("/api/"))));
        mvc.perform(get("/offline.html")).andExpect(status().isOk());
        mvc.perform(get("/js/pwa.js")).andExpect(status().isOk());
        mvc.perform(get("/js/account-form.js")).andExpect(status().isOk());
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        mvc.perform(get("/")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/api/todos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/mcp")).andExpect(redirectedUrl("/login"));
    }

    private Todo create(String name, String status, boolean daily, LocalDate scheduled, LocalDate due) {
        Todo todo = new Todo();
        todo.setTaskName(name);
        todo.setProgressStatus(status);
        todo.setDaily(daily);
        todo.setScheduledDate(scheduled);
        todo.setDueDate(due);
        assertEquals(1, todos.create(todo));
        return todo;
    }
}
