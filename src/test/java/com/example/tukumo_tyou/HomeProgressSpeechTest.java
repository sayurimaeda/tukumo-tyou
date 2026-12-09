package com.example.tukumo_tyou;

import com.example.tukumo_tyou.api.HolidayClient;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HomeProgressSpeechTest {
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
    private final TodoService todos = mock(TodoService.class);
    private final HomeController home = new HomeController(todos, mock(HolidayClient.class));

    @Test
    void readsStatusCountsAndOnlyTheExistingOverdueItemsInBothModes() {
        LocalDate due = today.minusDays(1);
        LocalDate previousYear = LocalDate.of(today.getYear() - 1, 12, 7);
        when(todos.search("", "asc")).thenReturn(List.of(
                task("完了した期限切れ", "COMPLETED", due, null, false),
                task("期限なしのお務め", "NOT_STARTED", null, today, false),
                task("資材発注", "IN_PROGRESS", due, today, false),
                task("点検報告書の提出", "NOT_STARTED", previousYear, null, false),
                task("過去の日付がある毎日のお務め", "NOT_STARTED", due, null, true),
                task("済んだ本日のお務め", "COMPLETED", today, null, false),
                task("明日期限のお務め", "IN_PROGRESS", today.plusDays(1), null, false)));

        for (String mode : List.of("TWO_STEP", "THREE_STEP")) {
            // A saved past date does not make a daily task overdue on a day off.
            var model = new ExtendedModelMap();
            home.home(model, new AppSettings(mode, "SIMPLE", "LIGHT", null, null, null, 0));
            String speech = (String) model.get("progressSpeech");
            String stateCounts = "TWO_STEP".equals(mode)
                    ? "完了が1件、未完了が2件です。" : "完了が1件、進行中が1件、未着手が1件です。";
            assertTrue(speech.startsWith("本日のお務めは3件です。" + stateCounts));
            assertEquals(2, model.get("overdueCount"));
            DateTimeFormatter dueFormat = DateTimeFormatter.ofPattern(
                    due.getYear() == today.getYear() ? "M月d日" : "yyyy年M月d日");
            assertTrue(speech.contains("期限を過ぎているお務めが2件あります。"
                    + "資材発注の期限は" + due.format(dueFormat) + "です。"
                    + "点検報告書の提出の期限は" + previousYear.getYear() + "年12月7日です。"));
            assertFalse(speech.contains("完了した期限切れ"));
            assertFalse(speech.contains("期限なしのお務め"));
            assertFalse(speech.contains("明日期限のお務め"));
            assertFalse(speech.contains("過去の日付がある毎日のお務め"));
        }
    }

    @Test
    void readsNoOverdueItemsWhenThereAreNone() {
        when(todos.search("", "asc")).thenReturn(List.of(
                task("本日締切", "NOT_STARTED", today, null, false)));
        var model = new ExtendedModelMap();
        home.home(model, AppSettings.DEFAULTS);
        assertEquals("本日のお務めは1件です。完了が0件、進行中が0件、未着手が1件です。"
                + "期限を過ぎているお務めはありません。", model.get("progressSpeech"));
    }

    private static Todo task(String name, String status, LocalDate due, LocalDate scheduled, boolean daily) {
        var todo = new Todo();
        todo.setTaskName(name);
        todo.setProgressStatus(status);
        todo.setDueDate(due);
        todo.setScheduledDate(scheduled);
        todo.setDaily(daily);
        return todo;
    }
}
