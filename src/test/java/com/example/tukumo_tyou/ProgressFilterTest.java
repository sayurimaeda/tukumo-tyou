package com.example.tukumo_tyou;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressFilterTest {
    @Test
    void storedProgressIsInterpretedInTheSelectedMode() {
        AppSettings three = AppSettings.DEFAULTS;
        AppSettings two = new AppSettings("TWO_STEP", "SIMPLE", "LIGHT", null, null, null, 127);
        LocalDate today = LocalDate.of(2026, 12, 3);
        Todo task = new Todo();
        task.setDueDate(today.minusDays(1));
        for (String stored : new String[]{"NOT_STARTED", "IN_PROGRESS", "NOT_COMPLETED"}) {
            task.setProgressStatus(stored);
            assertTrue(two.matchesFilter(task, "NOT_COMPLETED", today));
            assertEquals(stored.equals("IN_PROGRESS"), three.matchesFilter(task, "IN_PROGRESS", today));
            assertEquals(!stored.equals("IN_PROGRESS"), three.matchesFilter(task, "NOT_STARTED", today));
            assertTrue(three.matchesFilter(task, "OVERDUE", today));
        }
        task.setProgressStatus("COMPLETED");
        assertFalse(two.matchesFilter(task, "OVERDUE", today));
        assertFalse(three.matchesFilter(task, "OVERDUE", today));
        assertEquals("ALL", two.progressFilter("IN_PROGRESS"));
        assertEquals("ALL", three.progressFilter("NOT_COMPLETED"));
    }

    @org.junit.jupiter.api.Test
    void holidayWorkdayPolicyPreservesWeekdayMaskAndDefaultsToExistingBehavior() {
        var followsWeekday = new AppSettings("THREE_STEP", "SIMPLE", "LIGHT", null, null, null, 2, false);
        var holidayIsOff = new AppSettings("THREE_STEP", "SIMPLE", "LIGHT", null, null, null, 2, true);
        var monday = java.time.LocalDate.of(2026, 12, 7);
        var tuesday = monday.plusDays(1);
        org.junit.jupiter.api.Assertions.assertTrue(followsWeekday.worksOn(monday, true));
        org.junit.jupiter.api.Assertions.assertFalse(followsWeekday.worksOn(tuesday, true));
        org.junit.jupiter.api.Assertions.assertFalse(holidayIsOff.worksOn(monday, true));
        org.junit.jupiter.api.Assertions.assertTrue(holidayIsOff.worksOn(monday, false));
    }
}
