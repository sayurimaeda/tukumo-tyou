package com.example.tukumo_tyou;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Transactional
class SharedDeviceSettingsTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired AppSettingsService settings;
    @Autowired JdbcTemplate jdbc;
    @Autowired TodoService todos;

    private static final SharedPreferences PREFERENCES = new SharedPreferences(
            new SharedPreferences.Notice(true, "06:40"), new SharedPreferences.Notice(false, "19:15"),
            new SharedPreferences.Voice("standard", "companion", new BigDecimal("1.10"), null));

    private MockHttpServletRequestBuilder settingsPost(String revision, String preferences) {
        return post("/settings").param("progressMode", "THREE_STEP").param("displayMode", "YOKAI")
                .param("brightnessMode", "LIGHT").param("backgroundKey", "mist-purple")
                .param("companionCode", "kappa").param("settingsRevision", revision)
                .param("sharedPreferences", preferences);
    }

    private String revision() { return settings.sharedView(settings.load()).revision(); }

    @Test
    void firstImportIsExplicitAndStaleSettingsCannotReplaceSharedValues() throws Exception {
        jdbc.update("UPDATE app_settings SET shared_preferences=NULL WHERE owner_id=?", AccountScope.id());
        String initial = revision();
        mvc.perform(get("/api/shared-state")).andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.initialized").value(false))
                .andExpect(jsonPath("$.settings.preferences.morning.time").value("07:00"));

        mvc.perform(settingsPost(initial, SharedPreferences.json(PREFERENCES)).param("initialOnly", "true"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/shared-state")).andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.initialized").value(true))
                .andExpect(jsonPath("$.settings.preferences.morning.time").value("06:40"))
                .andExpect(jsonPath("$.settings.preferences.evening.enabled").value(false))
                .andExpect(jsonPath("$.settings.preferences.evening.time").value("19:15"))
                .andExpect(jsonPath("$.settings.preferences.voice.pitch").isEmpty())
                .andExpect(jsonPath("$.settings.companionCode").value("kappa"));
        String current = revision();
        assertNotEquals(initial, current);
        mvc.perform(settingsPost(initial, SharedPreferences.json(SharedPreferences.DEFAULTS)))
                .andExpect(status().isConflict());
        mvc.perform(settingsPost(current, SharedPreferences.json(SharedPreferences.DEFAULTS)).param("initialOnly", "true"))
                .andExpect(status().isConflict());
        assertEquals(current, revision());
        assertEquals(PREFERENCES, settings.sharedView(settings.load()).preferences());
        mvc.perform(settingsPost(current, "")).andExpect(status().is3xxRedirection());
        assertEquals(PREFERENCES, settings.sharedView(settings.load()).preferences());
    }

    @Test
    void rejectsInvalidValuesWithoutSavingEitherPartOfTheForm() throws Exception {
        String version = revision();
        String valid = SharedPreferences.json(PREFERENCES);
        for (String malformed : new String[] { "{", valid.replace("06:40", "25:01"),
                valid.replace("1.10", "3.0"), valid.replace("1.10", "1.03"),
                valid.replace("\"standard\"", "\"unexpected\""), valid.replace("\"pitch\":null", "\"pitch\":\"0.95\"") }) {
            mvc.perform(settingsPost(version, malformed)).andExpect(status().isBadRequest());
            assertEquals(version, revision());
        }
    }

    @Test
    void staleTaskEditKeepsDraftAndRejectsOverwritingNewProgress() throws Exception {
        Todo task = new Todo();
        task.setTaskName("共有検証-" + UUID.randomUUID());
        task.setDaily(true);
        task.setProgressStatus("NOT_STARTED");
        todos.create(task);
        var id = task.getTodoId();
        String old = todos.findById(id).editToken();
        String before = mvc.perform(get("/api/shared-state").param("scope", "todos"))
                .andReturn().getResponse().getContentAsString();
        todos.updateProgress(id, "COMPLETED");
        mvc.perform(post("/todos/{id}", id).param("taskName", "別端末の入力を保持").param("daily", "true")
                        .param("progressStatus", settings.load().settings().initialProgress()).param("editRevision", old))
                .andExpect(status().isConflict()).andExpect(content().string(containsString("別端末の入力を保持")));
        assertEquals("COMPLETED", todos.findById(id).getProgressStatus());
        assertNotNull(todos.findById(id).getCompletedAt());
        assertNotEquals(before, mvc.perform(get("/api/shared-state").param("scope", "todos"))
                .andReturn().getResponse().getContentAsString());
    }
}
