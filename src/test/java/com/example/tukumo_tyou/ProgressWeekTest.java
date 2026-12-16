package com.example.tukumo_tyou;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ProgressWeekTest {
    @Test
    void selectsMondayThroughSundayAcrossMonthAndYearBoundaries() {
        assertWeek("2026-11-01", "2026-10-26", "2026-11-01");
        assertWeek("2026-11-04", "2026-11-02", "2026-11-08");
        assertWeek("2026-11-09", "2026-11-09", "2026-11-15");
        assertWeek("2027-01-01", "2026-12-28", "2027-01-03");
    }

    private void assertWeek(String day, String start, String end) {
        var todos = mock(TodoService.class);
        var model = new ExtendedModelMap();
        LocalDate from = LocalDate.parse(start);
        LocalDate to = LocalDate.parse(end);
        new ProgressController(todos).progress(null, model, "week", LocalDate.parse(day), AppSettings.DEFAULTS);
        assertEquals(from, model.get("reviewFrom"));
        assertEquals(to, model.get("reviewTo"));
        verify(todos).search("", "asc", from, to);
    }
}
