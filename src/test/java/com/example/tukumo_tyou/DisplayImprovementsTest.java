package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Transactional
class DisplayImprovementsTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired TodoService todos;
    @Autowired TemplateService templates;
    @Autowired AppSettingsService settings;

    @Test
    void groupsDailyTasksAndExcludesThemFromOverdueEvenWithSavedDates() throws Exception {
        String key = "QA-" + UUID.randomUUID();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        Todo daily = add(key + "-daily", true, null, "NOT_STARTED");
        Todo datedDaily = add(key + "-dated-daily", true, today.minusDays(3), "IN_PROGRESS");
        Todo late = add(key + "-late", false, today.minusDays(3), "NOT_STARTED");
        Todo close = add(key + "-close", false, today.plusDays(1), "NOT_STARTED");
        Todo far = add(key + "-far", false, today.plusDays(2), "NOT_STARTED");
        add(key + "-completed-daily", true, today.minusDays(3), "COMPLETED");
        add(key + "-completed-once", false, today.minusDays(3), "COMPLETED");

        assertEquals(List.of(late, close, far, daily, datedDaily).stream().map(Todo::getTodoId).toList(),
                todos.searchPage(key, "asc", "INCOMPLETE", today, 1).todos().stream().map(Todo::getTodoId).toList());
        assertEquals(List.of(far, close, late, daily, datedDaily).stream().map(Todo::getTodoId).toList(),
                todos.searchPage(key, "desc", "INCOMPLETE", today, 1).todos().stream().map(Todo::getTodoId).toList());
        var overduePage = todos.searchPage(key, "asc", "OVERDUE", today, 1);
        assertEquals(1, overduePage.total());
        assertEquals(List.of(late.getTodoId()), overduePage.todos().stream().map(Todo::getTodoId).toList());

        String html = mvc.perform(get("/todos").param("keyword", key).param("status", "ALL"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(row(html, daily.getTaskName()).contains("todo-tag-daily"));
        assertFalse(row(html, daily.getTaskName()).contains("期限超過"));
        String datedDailyRow = row(html, datedDaily.getTaskName());
        assertFalse(datedDailyRow.contains("期限超過"));
        assertFalse(datedDailyRow.contains("is-overdue"));
        assertFalse(datedDailyRow.contains(datedDaily.getDueDate().format(DateTimeFormatter.ofPattern("yyyy年MM月dd日"))));
        assertTrue(datedDailyRow.contains("todo-tag-daily"));
        assertTrue(row(html, late.getTaskName()).contains("期限超過"));
        assertTrue(row(html, late.getTaskName()).contains("is-overdue"));
        assertFalse(row(html, key + "-completed-daily").contains("期限超過"));
        assertEquals(today.minusDays(3), todos.findById(datedDaily.getTodoId()).getDueDate());

        String progress = mvc.perform(get("/progress").param("status", "OVERDUE"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(firstTodoTable(progress).contains(late.getTaskName()));
        assertFalse(firstTodoTable(progress).contains(datedDaily.getTaskName()));
    }

    @Test
    void confirmsMoveAndKeepsRestoreAndPermanentDeleteDistinct() throws Exception {
        Todo todo = add("QA-" + UUID.randomUUID(), false, null, "NOT_STARTED");
        var id = todo.getTodoId();
        mvc.perform(get("/todos/{id}/delete", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("お務めを忘れ処へ移しますか？")))
                .andExpect(content().string(containsString("忘れ処から復元できます。")));
        assertNull(todos.findById(id).getDeletedAt());
        mvc.perform(post("/todos/{id}/delete", id)).andExpect(status().is3xxRedirection());
        assertTrue(todos.findTrash().stream().anyMatch(item -> id.equals(item.getTodoId())));
        mvc.perform(post("/trash/{id}/restore", id)).andExpect(redirectedUrl("/trash#trash-list"))
                .andExpect(flash().attribute("message", "お務めを復元しました。"));
        assertNull(todos.findById(id).getDeletedAt());
        mvc.perform(post("/todos/{id}/delete", id)).andExpect(status().is3xxRedirection());
        mvc.perform(post("/trash/{id}/delete", id)).andExpect(redirectedUrl("/trash#trash-list"))
                .andExpect(flash().attribute("message", "完全削除しました。"));
        assertFalse(todos.findTrash().stream().anyMatch(item -> id.equals(item.getTodoId())));
    }

    @Test
    void returnsToThePreviousAvailablePageAfterDeletingTheLastResult() throws Exception {
        LocalDate date = LocalDate.of(2030, 1, 1);
        Todo last = add("QA-page removed", false, date, "NOT_STARTED");
        for (int i = 1; i <= 10; i++) {
            add("QA-page " + i, false, date.plusDays(i), "NOT_STARTED");
        }
        mvc.perform(get("/todos/{id}/delete", last.getTodoId())
                        .param("keyword", "QA-page").param("order", "desc").param("status", "ALL").param("page", "2"))
                .andExpect(model().attribute("currentPage", 2));
        String location = mvc.perform(post("/todos/{id}/delete", last.getTodoId())
                        .param("keyword", "QA-page").param("order", "desc").param("status", "ALL").param("page", "2"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        assertNotNull(location);
        assertTrue(location.endsWith("#todo-list"));
        mvc.perform(get(java.net.URI.create(location.substring(0, location.indexOf('#')))))
                .andExpect(model().attribute("currentPage", 1))
                .andExpect(model().attribute("keyword", "QA-page"))
                .andExpect(model().attribute("order", "desc"))
                .andExpect(model().attribute("filter", "ALL"));
    }

    @Test
    void templateRowsKeepTheirOwnDailyFlagsOnEditAndApplication() throws Exception {
        String key = "QA-" + UUID.randomUUID();
        mvc.perform(post("/templates/save").param("name", key)
                .param("items", key + "-one\n\n" + key + "-two").param("daily", "true\ntrue\nfalse"))
                .andExpect(status().is3xxRedirection());
        TodoTemplate template = templates.findAll().stream().filter(item -> key.equals(item.getTemplateName()))
                .findFirst().orElseThrow();
        var id = template.getTemplateId();
        assertEquals(List.of(true, false), template.getItems().stream().map(TodoTemplate.Item::isDaily).toList());
        mvc.perform(get("/templates/{id}/edit", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("毎日のお務め")))
                .andExpect(content().string(containsString("data-template-daily")));
        mvc.perform(post("/templates/save").param("id", id.toString()).param("name", key)
                .param("items", key + "-one\n" + key + "-two").param("daily", "false\ntrue"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/templates/{id}/add", id)).andExpect(status().is3xxRedirection());
        assertFalse(todos.search(key + "-one", "asc").getFirst().getDaily());
        Todo daily = todos.search(key + "-two", "asc").getFirst();
        assertTrue(daily.getDaily());
        assertNull(daily.getDueDate());
    }

    @Test
    void settingsSuccessMarksThePageForBrowserNoticePersistence() throws Exception {
        var saved = settings.load().settings();
        var response = mvc.perform(post("/settings")
                        .param("progressMode", saved.progressMode())
                        .param("displayMode", saved.displayMode())
                        .param("brightnessMode", saved.brightnessMode())
                        .param("backgroundKey", saved.backgroundKey() == null ? "" : saved.backgroundKey())
                        .param("companionCode", saved.companionCode() == null ? "" : saved.companionCode())
                        .param("holidaysOff", Boolean.toString(saved.holidaysOff())))
                .andExpect(status().is3xxRedirection()).andReturn();
        mvc.perform(get("/settings").flashAttrs(response.getFlashMap()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("設定を保存しました。")));
        mvc.perform(get("/settings")).andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"settingsRevision\"")));
    }

    private Todo add(String name, boolean daily, LocalDate due, String progress) {
        Todo item = new Todo();
        item.setTaskName(name);
        item.setDaily(daily);
        item.setDueDate(due);
        item.setProgressStatus(progress);
        assertEquals(1, todos.create(item));
        return item;
    }

    @Test
    void voiceSettingsUseTheExistingFormAndSavedCompanionForSharedAudio() throws Exception {
        mvc.perform(get("/settings")).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"voice-settings\"")))
                .andExpect(content().string(containsString("id=\"voice-mode\"")))
                .andExpect(content().string(containsString("id=\"voice-tone\"")))
                .andExpect(content().string(containsString("id=\"voice-rate\"")))
                .andExpect(content().string(containsString("id=\"voice-pitch\"")))
                .andExpect(content().string(containsString("id=\"voice-preview\"")));
        mvc.perform(get("/settings").flashAttr("settingsMessage", "設定を保存しました。"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"voice-settings\"")));
        var savedCompanion = settings.load().settings().companionCode();
        if (savedCompanion != null) {
            mvc.perform(get("/progress")).andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-companion=\"" + savedCompanion + "\"")));
        }
    }

    private static String row(String html, String taskName) {
        int name = html.indexOf(">" + taskName + "</span>",html.indexOf("class=\"todo-table\""));
        assertTrue(name >= 0, taskName);
        return html.substring(html.lastIndexOf("<tr", name), html.indexOf("</tr>", name));
    }

    private static String firstTodoTable(String html) {
        int start = html.indexOf("<table class=\"todo-table\"");
        assertTrue(start >= 0, "primary todo table");
        int end = html.indexOf("</table>", start);
        assertTrue(end >= 0, "primary todo table end");
        return html.substring(start, end + "</table>".length());
    }
}
