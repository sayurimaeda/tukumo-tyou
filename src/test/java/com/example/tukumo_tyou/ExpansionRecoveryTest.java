package com.example.tukumo_tyou;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class ExpansionRecoveryTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired TodoService todos;
    @Autowired TemplateService templates;

    @Test void duplicateCanBeRegisteredWithoutChangingSource() throws Exception {
        Todo source = new Todo();
        source.setTaskName("複製復旧確認");
        source.setDaily(false);
        source.setProgressStatus("NOT_STARTED");
        todos.create(source);
        todos.updateProgress(source.getTodoId(), "COMPLETED");
        todos.setPinned(source.getTodoId(), true);
        var result = mvc.perform(get("/todos/{id}/duplicate", source.getTodoId()))
                .andExpect(status().isOk()).andReturn();
        Todo draft = (Todo) result.getModelAndView().getModel().get("todo");
        assertNull(draft.getTodoId());
        assertNull(draft.getCompletedAt());
        assertFalse(draft.isPinned());
        mvc.perform(post("/todos").param("taskName", draft.getTaskName()).param("daily", "false"))
                .andExpect(status().is3xxRedirection());
        var matches = todos.search("複製復旧確認", "asc");
        assertEquals(2, matches.size());
        Todo original = todos.findById(source.getTodoId());
        assertEquals("COMPLETED", original.getProgressStatus());
        assertNotNull(original.getCompletedAt());
        assertTrue(original.isPinned());
        Todo copy = matches.stream().filter(t -> !t.getTodoId().equals(source.getTodoId())).findFirst().orElseThrow();
        assertNotEquals("COMPLETED", copy.getProgressStatus());
        assertNull(copy.getCompletedAt());
        assertFalse(copy.isPinned());
    }

    @Test void templateCopyCanBeSavedWithoutUpdatingSource() throws Exception {
        var source = new TodoTemplate(null, "複製する雛形", java.util.List.of(new TodoTemplate.Item("点検", true)));
        templates.save(source);
        mvc.perform(get("/templates/{id}/duplicate", source.getTemplateId())).andExpect(status().isOk());
        mvc.perform(post("/templates/save").param("name", "複製後の雛形")
                .param("items", "点検").param("daily", "true")).andExpect(status().is3xxRedirection());
        assertEquals("複製する雛形", templates.find(source.getTemplateId()).getTemplateName());
        var copy = templates.findAll().stream().filter(t -> t.getTemplateName().equals("複製後の雛形")).findFirst().orElseThrow();
        assertNotEquals(source.getTemplateId(), copy.getTemplateId());
        assertTrue(copy.getItems().getFirst().isDaily());
    }
}
