package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Transactional
class NoticeHistoryTest extends ScopedRegressionTest {
    private static final String PATH = "/api/notice-history";
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
    @Autowired MockMvc mvc;
    @Autowired NoticeHistoryMapper history;
    @Autowired JdbcTemplate jdbc;

    @Test
    void listsLatestFirstAndDoesNotRecreateADeletedDelivery() throws Exception {
        LocalDate dayBefore = today.minusDays(1);
        history.record(dayBefore, "evening", dayBefore.atTime(16, 30), "前日のお触れ", "{}", AccountScope.id());
        deliver(today, "morning", "最初のお触れ");
        deliver(today, "morning", "重複のお触れ");

        mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].content").value("最初のお触れ"))
                .andExpect(jsonPath("$[0].occurredAt").isString())
                .andExpect(jsonPath("$[0].speechFacts").isString())
                .andExpect(jsonPath("$[0].readFlag").value(false))
                .andExpect(jsonPath("$[1].content").value("前日のお触れ"));

        mvc.perform(put(PATH + "/{date}/morning/read", today)).andExpect(status().isNoContent());
        mvc.perform(get(PATH)).andExpect(jsonPath("$[0].readFlag").value(true))
                .andExpect(jsonPath("$[1].readFlag").value(false));
        mvc.perform(put(PATH + "/read")).andExpect(status().isNoContent());
        mvc.perform(get(PATH)).andExpect(jsonPath("$[1].readFlag").value(true));

        mvc.perform(delete(PATH + "/{date}/morning", today)).andExpect(status().isNoContent());
        deliver(today, "morning", "別の端末のお触れ");
        mvc.perform(get(PATH)).andExpect(jsonPath("$.length()").value(1));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM notice_history
                WHERE owner_id = ? AND notice_date = ? AND kind = 'morning' AND deleted = TRUE
                AND content IS NULL AND speech_facts IS NULL
                """, Integer.class, AccountScope.id(), today));
    }

    @Test
    void retainsThirtyTokyoDatesAndDoesNotAcceptBackfill() throws Exception {
        LocalDate firstDay = today.minusDays(29);
        LocalDate expired = today.minusDays(30);
        history.record(firstDay, "morning", firstDay.atTime(7, 0), "保持対象", "{}", AccountScope.id());
        history.record(expired, "morning", expired.atTime(7, 0), "保持対象外", "{}", AccountScope.id());
        mvc.perform(get(PATH)).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].content").value("保持対象"));

        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body(expired, "evening", "過去のお触れ")))
                .andExpect(status().isBadRequest());
        deliver(today, "evening", "本日のお触れ");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM notice_history WHERE owner_id = ? AND notice_date = ?",
                Integer.class, AccountScope.id(), expired));
    }

    private void deliver(LocalDate date, String kind, String content) throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body(date, kind, content)))
                .andExpect(status().isNoContent());
    }

    private static String body(LocalDate date, String kind, String content) {
        return SharedPreferences.json(new NoticeHistoryController.Delivery(kind, content,
                new NoticeHistoryController.SpeechFacts(date, 0, false, 0, List.of(), List.of())));
    }
}
