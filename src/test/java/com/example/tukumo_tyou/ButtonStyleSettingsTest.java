package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class ButtonStyleSettingsTest {
    @BeforeEach
    void scope() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AccountScope.Principal(1, "qa", "", true, 0), null, java.util.List.of()));
    }

    @AfterEach
    void clearScope() { SecurityContextHolder.clearContext(); }

    @Test
    void legacyDatabaseKeepsHitodamaAndRejectsAnUnsavableChange() {
        AppSettingsMapper mapper = mock(AppSettingsMapper.class);
        AppSettingsService service = new AppSettingsService(mapper);
        AppSettingsService.Loaded loaded = service.load();
        assertFalse(loaded.canSaveButtonStyle());
        assertEquals(ButtonStyle.HITODAMA, loaded.buttonStyle());

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertEquals("settings", submit(service, loaded, ButtonStyle.OFUDA, response));
        assertEquals(409, response.getStatus());
        verify(mapper, never()).save(any(), any(), org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void migratedDatabaseSavesAndReadsTheSelectedStyle() {
        AppSettingsMapper mapper = mock(AppSettingsMapper.class);
        when(mapper.hasButtonStyle()).thenReturn(true);
        AppSettingsService service = new AppSettingsService(mapper);

        assertEquals("redirect:/settings", submit(service, service.load(), ButtonStyle.STONE,
                new MockHttpServletResponse()));
        verify(mapper).save(AppSettings.DEFAULTS, ButtonStyle.STONE, 1L);
        when(mapper.findButtonStyle(1L)).thenReturn(ButtonStyle.STONE);
        assertEquals(ButtonStyle.STONE, service.load().buttonStyle());
    }

    @Test
    void generatedSaveStatementIncludesTheNewColumnOnlyWhenAvailable() {
        Configuration configuration = new Configuration();
        configuration.addMapper(AppSettingsMapper.class);
        var statement = configuration.getMappedStatement(AppSettingsMapper.class.getName() + ".save");
        var parameters = new HashMap<String, Object>();
        parameters.put("settings", AppSettings.DEFAULTS);
        parameters.put("buttonStyle", null);
        assertFalse(statement.getBoundSql(parameters).getSql().contains("button_style"));
        parameters.put("buttonStyle", ButtonStyle.OFUDA);
        assertTrue(statement.getBoundSql(parameters).getSql().contains("button_style"));
    }

    private static String submit(AppSettingsService service, AppSettingsService.Loaded loaded,
                                 ButtonStyle style, MockHttpServletResponse response) {
        return new SettingsController(service).save("THREE_STEP", "SIMPLE", "LIGHT", "", "",
                style, null, null, loaded, new ExtendedModelMap(), response, new RedirectAttributesModelMap());
    }
}
