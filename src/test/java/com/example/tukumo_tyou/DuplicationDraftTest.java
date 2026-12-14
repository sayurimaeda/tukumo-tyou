package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DuplicationDraftTest {
    @Test
    void templateCopyHasNoIdAndPreservesDailyFlagsWithoutSaving() {
        var service = mock(TemplateService.class);
        var items = java.util.List.of(new TodoTemplate.Item("点検", true));
        when(service.find(7L)).thenReturn(new TodoTemplate(7L, "朝の点検", items));
        var model = new ExtendedModelMap();
        assertEquals("template-edit", new TemplateController(service).duplicate(
                7L, model, new RedirectAttributesModelMap()));
        assertEquals("", model.get("templateId"));
        assertEquals("朝の点検", model.get("templateName"));
        assertEquals(items, model.get("templateItems"));
        assertFalse(model.containsAttribute("editRevision"));
        verify(service).find(7L);
        verifyNoMoreInteractions(service);
    }
    @Test
    void copiesOnlyRegistrationFieldsWithoutWritingSource() {
        TodoService todos = mock(TodoService.class);
        AppSettings settings = mock(AppSettings.class);
        when(settings.initialProgress()).thenReturn("NOT_STARTED");
        Todo source = new Todo();
        source.setTodoId(BigInteger.ONE);
        source.setTaskName("資材の確認");
        source.setDueDate(LocalDate.of(2026, 12, 20));
        source.setDaily(true);
        source.setPinned(true);
        source.setProgressStatus("COMPLETED");
        source.setCompletedAt(LocalDateTime.now());
        when(todos.findById(BigInteger.ONE)).thenReturn(source);
        var model = new ExtendedModelMap();
        var controller = new HomeController(todos, null);
        assertEquals("create", controller.duplicate(BigInteger.ONE, model, new RedirectAttributesModelMap(), settings));
        Todo draft = (Todo) model.get("todo");
        assertNotSame(source, draft);
        assertEquals(source.getTaskName(), draft.getTaskName());
        assertEquals(source.getDueDate(), draft.getDueDate());
        assertEquals(true, draft.getDaily());
        assertNull(draft.getTodoId());
        assertNull(draft.getCompletedAt());
        assertNull(draft.getDeletedAt());
        assertFalse(draft.isPinned());
        assertEquals("NOT_STARTED", draft.getProgressStatus());
        assertEquals("COMPLETED", source.getProgressStatus());
        verify(todos).findById(BigInteger.ONE);
        verifyNoMoreInteractions(todos);
    }

    @Test
    void missingOrInaccessibleSourceDoesNotProduceDraft() {
        var todos = mock(TodoService.class);
        var model = new ExtendedModelMap();
        assertEquals("redirect:/todos", new HomeController(todos, null).duplicate(
                BigInteger.TEN, model, new RedirectAttributesModelMap(), mock(AppSettings.class)));
        assertFalse(model.containsAttribute("todo"));
        verify(todos).findById(BigInteger.TEN);
        verifyNoMoreInteractions(todos);
    }
}
