package com.example.tukumo_tyou;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Transactional
class TodoFeedbackTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired TodoService service;
    @Autowired org.mybatis.spring.SqlSessionTemplate sqlSession;

    private String page(String url) throws Exception {
        return mvc.perform(get(URI.create(url))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
                .replaceAll("(?s)<section id=\"history-tools-wrapper\".*?</section>", "");
    }

    private static String primaryTodoList(String html) {
        int start = html.indexOf("<table class=\"todo-table\"");
        assertTrue(start >= 0, "primary todo table");
        int end = html.indexOf("</table>", start);
        assertTrue(end >= 0, "primary todo table end");
        return html.substring(start, end + "</table>".length());
    }

    private String follow(String html, String label) throws Exception {
        var link = Pattern.compile("href=\"([^\"]+)\"[^>]*>" + label + "</a>").matcher(html);
        assertTrue(link.find(), label);
        return page(link.group(1).replace("&amp;", "&"));
    }

    @Test
    void mixedListNavigationAndCompletionHistory() throws Exception {
        String key = UUID.randomUUID().toString();
        Todo last = null;
        for (int i = 0; i < 12; i++) {
            last = new Todo();
            last.setTaskName(key + "-" + String.format("%02d", i));
            last.setDueDate(LocalDate.of(2030, 1, 1).plusDays(i));
            last.setProgressStatus("NOT_COMPLETED");
            assertEquals(1, service.create(last));
        }
        var id = last.getTodoId();
        assertEquals(1, service.updateProgress(id, "COMPLETED"));
        var timestamp = service.findById(id).getCompletedAt();
        assertNotNull(timestamp);
        String first = page("/todos?keyword=" + key + "&order=desc");
        assertFalse(primaryTodoList(first).contains(last.getTaskName()));
        for (int i = 1; i <= 10; i++) assertTrue(primaryTodoList(first).contains(key + "-" + String.format("%02d", i)));
        assertFalse(primaryTodoList(first).contains(key + "-00"));
        String second = follow(first, "次へ");
        assertTrue(primaryTodoList(second).contains(key + "-00"));
        for (int i = 1; i <= 11; i++) assertFalse(primaryTodoList(second).contains(key + "-" + String.format("%02d", i)));
        String back = follow(second, "前へ");
        assertTrue(primaryTodoList(back).contains(key + "-10"));
        assertFalse(primaryTodoList(back).contains(key + "-00"));
        String done = page("/todos?status=COMPLETED&keyword=" + key);
        assertTrue(primaryTodoList(done).contains(last.getTaskName()));
        assertTrue(primaryTodoList(done).contains(timestamp.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))));
        // Use a distinct historical instant so an erroneous reset cannot pass within the same second.
        jdbc.update("UPDATE todos SET completed_at='2020-01-02 03:04:05' WHERE todo_id=?", id);
        assertEquals(1, service.updateProgress(id, "COMPLETED"));
        assertEquals(java.time.LocalDateTime.of(2020,1,2,3,4,5), service.findById(id).getCompletedAt());
        assertEquals(1, service.updateProgress(id, "NOT_COMPLETED"));
        assertNull(service.findById(id).getCompletedAt());
    }
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(strings = {"TWO_STEP", "THREE_STEP"})
    void defaultListAndApiReflectModeAndStatusTransitions(String mode) throws Exception {
        jdbc.update("UPDATE app_settings SET progress_mode=? WHERE owner_id=?", mode, AccountScope.id());
        String key = UUID.randomUUID().toString();
        String initial = mode.equals("TWO_STEP") ? "NOT_COMPLETED" : "NOT_STARTED";
        Todo open = createFixture(key + "-open", initial);
        Todo changing = createFixture(key + "-changing", initial);
        if (mode.equals("THREE_STEP")) {
            assertEquals(1, service.updateProgress(open.getTodoId(), "IN_PROGRESS"));
            createFixture(key + "-waiting", "NOT_STARTED");
        }
        String endpoint = "/api/todos/" + changing.getTodoId();
        apiUpdate(endpoint, changing.getTaskName(), "COMPLETED");
        var completed = service.findById(changing.getTodoId()).getCompletedAt();
        assertNotNull(completed);
        String iso = completed.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        mvc.perform(get(endpoint)).andExpect(jsonPath("$.completedAt").value(iso));
        mvc.perform(get("/api/todos").param("keyword", changing.getTaskName()))
                .andExpect(jsonPath("$[0].completedAt").value(iso));
        String list = page("/todos?keyword=" + key);
        assertTrue(primaryTodoList(list).contains(open.getTaskName()));
        if (mode.equals("THREE_STEP")) assertTrue(primaryTodoList(list).contains(key + "-waiting"));
        assertFalse(primaryTodoList(list).contains(changing.getTaskName()));
        assertTrue(primaryTodoList(page("/todos?keyword=" + key + "&status=COMPLETED"))
                .contains(completed.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))));
        jdbc.update("UPDATE todos SET completed_at='2020-01-02 03:04:05' WHERE todo_id=?", changing.getTodoId());
        // Direct fixture SQL bypasses MyBatis inside this test's single outer transaction.
        sqlSession.clearCache();
        apiUpdate(endpoint, changing.getTaskName(), "COMPLETED");
        mvc.perform(get(endpoint)).andExpect(jsonPath("$.completedAt").value("2020-01-02T03:04:05"));
        apiUpdate(endpoint, changing.getTaskName(), initial);
        mvc.perform(get(endpoint)).andExpect(jsonPath("$.completedAt").isEmpty());
        assertTrue(page("/todos?keyword=" + key).contains(changing.getTaskName()));
    }

    private Todo createFixture(String name, String status) {
        Todo todo = new Todo();
        todo.setTaskName(name);
        todo.setProgressStatus(status);
        assertEquals(1, service.create(todo));
        return todo;
    }

    private void apiUpdate(String endpoint, String name, String progress) throws Exception {
        var snapshot=mvc.perform(get(endpoint)).andExpect(status().isOk()).andReturn();
        String revision=tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(snapshot.getResponse().getContentAsString()).path("editRevision").asString();
        mvc.perform(put(endpoint)
                .contentType("application/json")
                .content("{\"taskName\":\"" + name + "\",\"progressStatus\":\"" + progress + "\",\"editRevision\":\"" + revision + "\"}"))
                .andExpect(status().isOk());
    }
}
