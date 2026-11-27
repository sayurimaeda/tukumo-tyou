package com.example.tukumo_tyou.api;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HolidayClient {

    private static final String HOLIDAYS_URL = "https://holidays-jp.github.io/api/v1/date.json";

    private final RestClient restClient = RestClient.create();

    public Map<String, String> getHolidays(LocalDate from, LocalDate to) {
        Map<String, String> holidays = restClient.get()
                .uri(HOLIDAYS_URL)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, String>>() { });

        Map<String, String> filteredHolidays = new LinkedHashMap<>();
        holidays.forEach((dateText, holidayName) -> {
            LocalDate date = LocalDate.parse(dateText);
            boolean afterStart = from == null || !date.isBefore(from);
            boolean beforeEnd = to == null || !date.isAfter(to);
            if (afterStart && beforeEnd) {
                filteredHolidays.put(dateText, holidayName);
            }
        });
        return filteredHolidays;
    }
}
