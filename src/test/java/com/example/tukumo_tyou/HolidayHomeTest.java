package com.example.tukumo_tyou;

import com.example.tukumo_tyou.api.HolidayClient;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HolidayHomeTest {
    @Test
    void holidayOffSuppressesOnlyAutomaticTasksAndPreservesExplicitDates() {
        var today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        var todos = mock(TodoService.class);
        var holidays = mock(HolidayClient.class);
        var daily = new Todo(); daily.setDaily(true);
        var due = new Todo(); due.setDueDate(today);
        var scheduled = new Todo(); scheduled.setDaily(true); scheduled.setScheduledDate(today);
        when(todos.search("", "asc")).thenReturn(List.of(daily, due, scheduled));
        when(holidays.getHolidays(today, today)).thenReturn(Map.of(today.toString(), "test holiday"));
        var controller = new HomeController(todos, holidays);
        var model = new ExtendedModelMap();
        controller.home(model, new AppSettings("THREE_STEP", "YOKAI", "LIGHT", null, null, null, 127, true));
        assertEquals(List.of(due, scheduled), model.get("todayTodos"));
        controller.home(model, new AppSettings("THREE_STEP", "YOKAI", "LIGHT", null, null, null, 127, false));
        assertEquals(List.of(daily, due, scheduled), model.get("todayTodos"));
        controller.home(model, new AppSettings("THREE_STEP", "YOKAI", "LIGHT", null, null, null, 0, false));
        assertEquals(List.of(due, scheduled), model.get("todayTodos"));
    }

    @Test
    void holidayServiceFailureKeepsConfiguredWeekdayBehavior() {
        var todos = mock(TodoService.class);
        var holidays = mock(HolidayClient.class);
        var daily = new Todo(); daily.setDaily(true);
        when(todos.search("", "asc")).thenReturn(List.of(daily));
        when(holidays.getHolidays(any(), any())).thenThrow(new org.springframework.web.client.ResourceAccessException("offline"));
        var model = new ExtendedModelMap();
        new HomeController(todos, holidays).home(model,
                new AppSettings("THREE_STEP", "YOKAI", "LIGHT", null, null, null, 127, true));
        assertEquals(List.of(daily), model.get("todayTodos"));
    }
}
