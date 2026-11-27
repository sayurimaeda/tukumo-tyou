package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class CalendarController {

    @GetMapping("/calendar")
    public String calendar(@RequestParam(value = "year", required = false) Integer year,
                           @RequestParam(value = "month", required = false) Integer month,
                           Model model) {
        YearMonth currentMonth = YearMonth.from(ZonedDateTime.now(ZoneId.of("Asia/Tokyo")));
        YearMonth displayMonth = YearMonth.of(
                year == null ? currentMonth.getYear() : year,
                month == null ? currentMonth.getMonthValue() : month);

        LocalDate firstDay = displayMonth.atDay(1);
        LocalDate lastDay = displayMonth.atEndOfMonth();
        int firstCellIndex = firstDay.getDayOfWeek().getValue() % 7;
        List<LocalDate> calendarDays = new ArrayList<>(Collections.nCopies(42, null));
        for (int day = 1; day <= displayMonth.lengthOfMonth(); day++) {
            calendarDays.set(firstCellIndex + day - 1, displayMonth.atDay(day));
        }

        YearMonth previousMonth = displayMonth.minusMonths(1);
        YearMonth nextMonth = displayMonth.plusMonths(1);

        model.addAttribute("displayYear", displayMonth.getYear());
        model.addAttribute("displayMonth", displayMonth.getMonthValue());
        model.addAttribute("firstDay", firstDay);
        model.addAttribute("lastDay", lastDay);
        model.addAttribute("calendarDays", calendarDays);
        model.addAttribute("previousYear", previousMonth.getYear());
        model.addAttribute("previousMonth", previousMonth.getMonthValue());
        model.addAttribute("nextYear", nextMonth.getYear());
        model.addAttribute("nextMonth", nextMonth.getMonthValue());
        model.addAttribute("weekdays", List.of("日", "月", "火", "水", "木", "金", "土"));
        return "calendar";
    }
}
