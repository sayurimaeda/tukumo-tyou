package com.example.tukumo_tyou.portfolio;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PortfolioWebConfigurationTest {
    @Test
    void onlyReadRequestsReachTheApplication() throws Exception {
        Filter filter = new PortfolioWebConfiguration("demo_reader").portfolioReadOnlyFilter();
        for (String method : new String[]{"GET", "HEAD"}) {
            var chain = new MockFilterChain();
            filter.doFilter(new MockHttpServletRequest(method, "/api/todos"),
                    new MockHttpServletResponse(), chain);
            assertNotNull(chain.getRequest());
        }
        for (String path : new String[]{"/api/todos", "/settings", "/progress/status",
                "/templates/save", "/trash/1/delete", "/todos/1/pin", "/mcp", "/api/notice-history", "/api/notice-history/read",
                "/api/notice-history/2026-12-09/morning", "/api/notice-history/2026-12-09/morning/read"}) {
            for (String method : new String[]{"POST", "PUT", "PATCH", "DELETE"}) {
                var chain = new MockFilterChain();
                var response = new MockHttpServletResponse();
                filter.doFilter(new MockHttpServletRequest(method, path), response, chain);
                assertNull(chain.getRequest());
                assertEquals(403, response.getStatus());
            }
        }
    }

    @Test
    void rejectsRootAndReportsDatabaseUnavailabilityWithoutDetails() {
        assertThrows(IllegalStateException.class, () -> new PortfolioWebConfiguration("root"));
        assertThrows(IllegalStateException.class, () -> new PortfolioWebConfiguration(""));
        var db = mock(JdbcTemplate.class);
        var controller = new PortfolioReadinessController(db);
        when(db.queryForObject("SELECT 1 FROM app_settings WHERE owner_id = 1", Integer.class))
                .thenReturn(1).thenThrow(new DataAccessResourceFailureException("internal detail"));
        assertEquals(200, controller.readiness().getStatusCode().value());
        var unavailable = controller.readiness();
        assertEquals(503, unavailable.getStatusCode().value());
        assertNull(unavailable.getBody());
    }
}
