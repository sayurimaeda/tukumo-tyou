package com.example.tukumo_tyou;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class TemplateSuggestionsTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired TemplateService templates;
    @Autowired TodoService todos;
    @Autowired AppSettingsService settings;
    private final org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();

    private String create(String name) throws Exception {
        var confirmation = mvc.perform(post("/todos/confirm").session(session).param("taskName", name))
                .andExpect(status().isOk()).andReturn();
        String ticket = (String) confirmation.getModelAndView().getModel().get("createTicket");
        assertNotNull(ticket);
        var result = mvc.perform(post("/todos").session(session).param("taskName", name).param("createTicket", ticket))
                .andExpect(redirectedUrl("/todos")).andReturn();
        return (String) result.getFlashMap().get("suggestedId");
    }

    private void respond(String id, String decision) throws Exception {
        mvc.perform(post("/templates/suggestion").param("todoId", id).param("decision", decision)
                .param("templateName", "資材の購入")).andExpect(redirectedUrl("/todos"));
    }

    private String offer() throws Exception {
        assertNull(create("配管購入"));
        String id = create(" 配管購入 ");
        assertNotNull(id);
        return id;
    }

    @Test void onlyApprovalCreatesOnceAndKeepsTheOriginalTaskName() throws Exception {
        String id = offer();
        assertTrue(templates.findAll().isEmpty());
        mvc.perform(get("/todos").flashAttr("suggestedId", id).flashAttr("suggestedName", "配管購入"))
                .andExpect(content().string(containsString("今回は登録しない")));
        respond(id, "save");
        respond(id, "save");
        assertEquals(1, templates.findAll().size());
        assertEquals("配管購入", templates.findAll().getFirst().getItems().getFirst().getTaskName());
        assertNull(create("配管購入"));
        assertNull(create("配管購入"));
    }

    @Test void declineDoesNotCreateOrPromptAgainOnNextRegistration() throws Exception {
        String id = offer();
        respond(id, "later");
        respond(id, "save");
        assertTrue(templates.findAll().isEmpty());
        assertNull(create("配管購入"));
        assertNotNull(create("配管購入"));
    }

    @Test void muteIsPerTaskAndIsNotGlobal() throws Exception {
        respond(offer(), "mute");
        for (int i=0; i<4; i++) assertNull(create("配管購入"));
        assertNull(create("電線購入"));
        assertNotNull(create("電線購入"));
        assertTrue(templates.findAll().isEmpty());
    }

    @Test void voiceApiAndFormShareTheCountAndStillReturnTheTodo() throws Exception {
        assertNull(create("配管購入"));
        mvc.perform(post("/api/todos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"taskName\":\"配管購入\",\"daily\":false}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.taskName").value("配管購入"))
                .andExpect(header().exists("X-Template-Suggestion"));
    }

    @Test void importedAndGeneratedTasksDoNotCountAndManualTemplatesSuppressOffers() throws Exception {
        for (int i=0; i<3; i++) {
            Todo t = new Todo();
            t.setTaskName("配管購入"); t.setDaily(false); t.setProgressStatus("NOT_STARTED");
            todos.create(t);
        }
        assertNull(create("配管購入"));
        templates.save(new TodoTemplate(null, "朝の調達", List.of(new TodoTemplate.Item("配管購入",false))));
        assertNull(create("配管購入"));
        assertEquals(1, templates.findAll().size());
    }

    @Test void differentOwnersCannotShareOffersOrDecisions() throws Exception {
        String id = offer();
        var first = SecurityContextHolder.getContext().getAuthentication();
        createAccountScope();
        respond(id, "save");
        assertTrue(templates.findAll().isEmpty());
        assertNull(create("配管購入"));
        respond(create("配管購入"), "mute");
        SecurityContextHolder.getContext().setAuthentication(first);
        respond(id, "save");
        assertEquals(1,templates.findAll().size());
    }

    @Test void sharedOffPersistsAndKeepsManualTemplateRegistrationAvailable() throws Exception {
        var original = settings.sharedView(settings.load());
        var p = original.preferences();
        assertTrue(p.templateSuggestions());
        var off = new SharedPreferences(p.morning(),p.evening(),p.voice(),p.weather(),p.noticeOptions(),false);
        mvc.perform(post("/settings").param("progressMode","THREE_STEP").param("displayMode","YOKAI")
                .param("brightnessMode","LIGHT").param("backgroundKey","mist-purple").param("companionCode","kappa")
                .param("settingsRevision",original.revision()).param("sharedPreferences",SharedPreferences.json(off)))
                .andExpect(redirectedUrl("/settings"));
        assertFalse(settings.sharedView(settings.load()).preferences().templateSuggestions());
        assertNull(create("配管購入"));
        assertNull(create("配管購入"));
        mvc.perform(post("/templates/save").param("name","手動登録").param("items","配管購入"))
                .andExpect(redirectedUrl("/templates#template-list"));
        assertEquals(1,templates.findAll().size());
        createAccountScope();
        assertTrue(settings.sharedView(settings.load()).preferences().templateSuggestions());
    }

    @Test void scheduleDisplayIncludesEndYearWhenNeeded() {
        Todo todo = new Todo();
        assertEquals("時刻指定なし",todo.scheduleLabel());
        todo.setStartsAt(LocalDateTime.parse("2026-12-15T20:02"));
        todo.setEndsAt(LocalDateTime.parse("2026-12-18T20:02"));
        assertEquals("実施：2026年12月15日 20:02 ～ 12月18日 20:02",todo.scheduleLabel());
        todo.setEndsAt(LocalDateTime.parse("2027-01-01T00:00"));
        assertTrue(todo.scheduleLabel().contains("2027年1月1日 00:00"));
    }

    @Test void existingSettingsAndBackupsWithoutSuggestionFlagDefaultToOn() {
        String legacy = SharedPreferences.json(SharedPreferences.DEFAULTS).replace(",\"templateSuggestions\":true", "");
        assertFalse(legacy.contains("templateSuggestions"));
        assertTrue(SharedPreferences.parse(legacy).templateSuggestions());
        assertTrue(tools.jackson.databind.json.JsonMapper.builder().build()
                .readValue(legacy, SharedPreferences.class).templateSuggestions());
    }
}
