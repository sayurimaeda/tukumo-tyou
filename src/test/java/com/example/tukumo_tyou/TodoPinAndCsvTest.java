package com.example.tukumo_tyou;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Transactional
class TodoPinAndCsvTest extends ScopedRegressionTest {
    private static final String CSV = "/api/todos.csv";
    private static final String HEADER = "\uFEFF\"お務め名\",\"期限・頻度\",\"進捗状態\",\"完了日時\",\"印\"\r\n";
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
    @Autowired MockMvc mvc;
    @Autowired TodoService todos;
    @Autowired AppSettingsService settings;

    @Test
    void pinningChangesTheOrderBeforePaginationAndOnlyUpdatesThePin() throws Exception {
        String key = "PIN-" + UUID.randomUUID();
        Todo firstDaily = add(key + "-daily-first", true, today.minusDays(10), "NOT_STARTED");
        Todo secondDaily = add(key + "-daily-second", true, null, "NOT_STARTED");
        List<Todo> singles = IntStream.range(0, 11)
                .mapToObj(i -> add(key + "-one-" + i, false, today.plusDays(i), "NOT_STARTED")).toList();
        Todo completed = add(key + "-done", false, null, "IN_PROGRESS");
        todos.updateProgress(completed.getTodoId(), "COMPLETED");
        Todo stored = todos.findById(completed.getTodoId());
        String versionBefore = pageVersion();

        var response = mvc.perform(post("/todos/{id}/pin", secondDaily.getTodoId())
                        .param("pinned", "true").param("keyword", key).param("order", "desc")
                        .param("status", "INCOMPLETE").param("page", "2"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse();
        String redirect = URLDecoder.decode(response.getRedirectedUrl(), StandardCharsets.UTF_8);
        for (String condition : List.of("keyword=" + key, "order=desc", "status=INCOMPLETE", "page=2")) {
            assertTrue(redirect.contains(condition), redirect);
        }
        assertNotEquals(versionBefore, pageVersion());
        todos.setPinned(singles.get(7).getTodoId(), true);
        todos.setPinned(firstDaily.getTodoId(), true);
        todos.setPinned(completed.getTodoId(), true);
        Todo pinnedCompleted = todos.findById(completed.getTodoId());
        assertTrue(pinnedCompleted.isPinned());
        assertNotEquals(stored.editToken(), pinnedCompleted.editToken());
        assertNotNull(pinnedCompleted.getCompletedAt());
        assertEquals(stored.getCompletedAt(), pinnedCompleted.getCompletedAt());
        stored.setTaskName(stored.getTaskName() + "-変更");
        assertEquals(1, todos.updateFromForm(stored, pinnedCompleted.editToken(), AppSettings.DEFAULTS, false));
        assertTrue(todos.findById(completed.getTodoId()).isPinned());

        for (String order : List.of("asc", "desc")) {
            var firstPage = todos.searchPage(key, order, "INCOMPLETE", today, 1);
            var secondPage = todos.searchPage(key, order, "INCOMPLETE", today, 2);
            assertEquals(List.of(singles.get(7).getTodoId(), firstDaily.getTodoId(), secondDaily.getTodoId()),
                    firstPage.todos().subList(0, 3).stream().map(Todo::getTodoId).toList());
            assertEquals(10, firstPage.todos().size());
            assertEquals(3, secondPage.todos().size());
            assertEquals(0, todos.searchPage(key, order, "OVERDUE", today, 1).total());
        }
        mvc.perform(post("/todos/{id}/pin", secondDaily.getTodoId()).param("pinned", "false"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/todos/{id}/pin", secondDaily.getTodoId()).param("pinned", "false"))
                .andExpect(status().is3xxRedirection());
        assertFalse(todos.findById(secondDaily.getTodoId()).isPinned());
        todos.delete(secondDaily.getTodoId());
        todos.setPinned(secondDaily.getTodoId(), true);
        assertTrue(todos.findTrash().stream()
                .anyMatch(todo -> secondDaily.getTodoId().equals(todo.getTodoId()) && !todo.isPinned()));
    }

    @Test
    void csvUsesSameFiltersAndOrderWithoutPaginationAndDoesNotModifyTasks() throws Exception {
        String key = "CSV-" + UUID.randomUUID();
        saveProgressMode("THREE_STEP");
        Todo daily = add(key + "-毎日", true, today.minusDays(10), "NOT_STARTED");
        todos.setPinned(daily.getTodoId(), true);
        Todo overdue = add(key + "-遅延", false, today.minusDays(1), "IN_PROGRESS");
        Todo completed = add(key + "-完了", false, null, "IN_PROGRESS");
        todos.updateProgress(completed.getTodoId(), "COMPLETED");
        Todo trashed = add(key + "-忘れ処", false, null, "NOT_STARTED");
        todos.delete(trashed.getTodoId());
        String complex = key + "、引継ぎ,\"確認\"\n2行目";
        Todo complexTodo = add(complex, false, today, "NOT_STARTED");
        List<String> formulaNames = List.of("=" + key, "+" + key, "-" + key, "@" + key,
                " \u200b =" + key, " \t" + key, "\r" + key, "\n" + key, "　＝" + key);
        formulaNames.forEach(name -> add(name, false, null, "NOT_STARTED"));
        assertEquals(12, todos.searchPage(key, "desc", "INCOMPLETE", today, 1).total());
        String versionBefore = pageVersion();

        String export = csv(key, "desc", null);
        assertTrue(export.startsWith(HEADER + "\"" + daily.getTaskName() + "\",\"毎日\",\"未着手\",\"\",\"あり\"\r\n"));
        assertTrue(export.contains("\"" + complex.replace("\"", "\"\"") + "\""));
        for (String name : formulaNames) assertTrue(export.contains("\"'" + name + "\""), name);
        assertTrue(export.indexOf(complex.replace("\"", "\"\"")) < export.indexOf(overdue.getTaskName()));
        assertEquals(13, export.split("\r\n").length);
        assertFalse(export.contains(completed.getTaskName()));
        assertFalse(export.contains(trashed.getTaskName()));
        String overdueExport = csv(key, "asc", "OVERDUE");
        assertTrue(overdueExport.contains(overdue.getTaskName()));
        assertFalse(overdueExport.contains(daily.getTaskName()));
        LocalDateTime completion = todos.findById(completed.getTodoId()).getCompletedAt();
        assertTrue(csv(key, "asc", "COMPLETED").contains(completion.format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"))));
        assertEquals(HEADER, csv(key + "-missing", "asc", "ALL"));
        assertEquals(versionBefore, pageVersion());
        assertEquals(complex, todos.findById(complexTodo.getTodoId()).getTaskName());

        saveProgressMode("TWO_STEP");
        assertTrue(csv(key, "asc", "INCOMPLETE").contains("\"未完了\""));
        assertFalse(csv(key, "asc", "INCOMPLETE").contains("\"進行中\""));
        mvc.perform(get("/api/todos").param("keyword", daily.getTaskName()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].taskName").value(daily.getTaskName()))
                .andExpect(jsonPath("$[0].pinned").doesNotExist());
    }

    private Todo add(String name, boolean daily, LocalDate due, String progress) {
        Todo todo = new Todo();
        todo.setTaskName(name);
        todo.setDaily(daily);
        todo.setDueDate(due);
        todo.setProgressStatus(progress);
        assertEquals(1, todos.create(todo));
        return todo;
    }

    private void saveProgressMode(String progressMode) {
        var loaded = settings.load();
        var current = loaded.settings();
        settings.save(new AppSettings(progressMode, current.displayMode(), current.brightnessMode(), current.backgroundKey(),
                current.companionCode(), current.themeColor(), current.workdayMask(), current.holidaysOff()),
                loaded.buttonStyle(), loaded);
    }

    private String csv(String keyword, String order, String filter) throws Exception {
        var request = get(CSV).param("keyword", keyword).param("order", order).param("page", "2");
        if (filter != null) request.param("status", filter);
        var data = mvc.perform(request).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"todos.csv\""))
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf},
                Arrays.copyOf(data, 3));
        return new String(data, StandardCharsets.UTF_8);
    }

    private String pageVersion() throws Exception {
        String json = mvc.perform(get("/api/shared-state").param("scope", "todos"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.pageVersion");
    }
}
