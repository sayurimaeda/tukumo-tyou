package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.ZoneId;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DisplayImprovementsTest {
    @Autowired MockMvc mvc;
    @Autowired TodoService todos;
    @Autowired TemplateService templates;
    @Autowired AppSettingsService settings;

    @Test
    void groupsDailyTasksAndUsesOnlyExplicitOverdueDeadlines() throws Exception {
        String key = "QA-" + UUID.randomUUID();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        Todo daily = add(key + "-daily", true, null, "NOT_STARTED");
        Todo datedDaily = add(key + "-dated-daily", true, today.minusDays(3), "IN_PROGRESS");
        Todo close = add(key + "-close", false, today.plusDays(1), "NOT_STARTED");
        Todo far = add(key + "-far", false, today.plusDays(2), "NOT_STARTED");
        add(key + "-completed-daily", true, today.minusDays(3), "COMPLETED");

        assertEquals(List.of(close, far, daily, datedDaily).stream().map(Todo::getTodoId).toList(),
                todos.searchPage(key, "asc", "INCOMPLETE", today, 1).todos().stream().map(Todo::getTodoId).toList());
        assertEquals(List.of(far, close, daily, datedDaily).stream().map(Todo::getTodoId).toList(),
                todos.searchPage(key, "desc", "INCOMPLETE", today, 1).todos().stream().map(Todo::getTodoId).toList());
        assertEquals(List.of(datedDaily.getTodoId()),
                todos.searchPage(key, "asc", "OVERDUE", today, 1).todos().stream().map(Todo::getTodoId).toList());

        String html = mvc.perform(get("/todos").param("keyword", key).param("status", "ALL"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(row(html, daily.getTaskName()).contains("todo-tag-daily"));
        assertFalse(row(html, daily.getTaskName()).contains("期限超過"));
        assertTrue(row(html, datedDaily.getTaskName()).contains("期限超過"));
        assertTrue(row(html, datedDaily.getTaskName()).contains("todo-tag-daily"));
        assertFalse(row(html, key + "-completed-daily").contains("期限超過"));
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
        mvc.perform(post("/trash/{id}/restore", id)).andExpect(status().is3xxRedirection());
        assertNull(todos.findById(id).getDeletedAt());
        mvc.perform(post("/todos/{id}/delete", id)).andExpect(status().is3xxRedirection());
        mvc.perform(post("/trash/{id}/delete", id)).andExpect(status().is3xxRedirection());
        assertFalse(todos.findTrash().stream().anyMatch(item -> id.equals(item.getTodoId())));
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
        assertTrue(todos.search(key + "-two", "asc").getFirst().getDaily());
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
                .andExpect(content().string(containsString("data-settings-saved=\"true\"")));
        mvc.perform(get("/settings")).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-settings-saved=\"false\"")));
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

    private static String row(String html, String taskName) {
        int name = html.indexOf(">" + taskName + "</span>");
        assertTrue(name >= 0, taskName);
        return html.substring(html.lastIndexOf("<tr", name), html.indexOf("</tr>", name));
    }
}
