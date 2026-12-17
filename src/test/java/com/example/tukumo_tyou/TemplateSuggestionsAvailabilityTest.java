package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

class TemplateSuggestionsAvailabilityTest {
    @Test void suggestionAvailabilityFollowsTheSelectedSchemasTableInsteadOfAPortSpecificUrl() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true, false);
        assertTrue(TemplateSuggestions.schemaAvailable(jdbc));
        assertFalse(TemplateSuggestions.schemaAvailable(jdbc));
        verify(jdbc, times(2)).queryForObject(anyString(), eq(Boolean.class));
    }

    @Test void aDatabaseWithoutTheOptionalFeatureTableKeepsOtherSettingsAvailable() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class)))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic database error"));
        var service = new TemplateSuggestions(jdbc, mock(TodoMapper.class), mock(TemplateService.class),
                mock(AppSettingsMapper.class), mock(TransactionTemplate.class));
        assertFalse(service.available());
    }
}
