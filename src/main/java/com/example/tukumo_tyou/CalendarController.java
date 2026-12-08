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
                           @RequestParam(value = "view", required = false) String view,
                           @RequestParam(value = "date", required = false) LocalDate date,
                           Model model) {
        boolean weekly = "week".equals(view);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        LocalDate anchorDate = date == null ? today : date;
        YearMonth currentMonth = YearMonth.from(today);
        YearMonth selectedMonth = year != null || month != null
                ? YearMonth.of(year == null ? currentMonth.getYear() : year,
                        month == null ? currentMonth.getMonthValue() : month)
                : weekly && date != null ? YearMonth.from(date) : currentMonth;
        YearMonth displayMonth = selectedMonth;
        LocalDate firstDay = weekly
                ? anchorDate.minusDays(anchorDate.getDayOfWeek().getValue() % 7)
                : displayMonth.atDay(1);
        LocalDate lastDay = weekly ? firstDay.plusDays(6) : displayMonth.atEndOfMonth();
        int firstCellIndex = firstDay.getDayOfWeek().getValue() % 7;
        List<LocalDate> calendarDays = new ArrayList<>(Collections.nCopies(weekly ? 7 : 42, null));
        if (weekly) {
            for (int i = 0; i < 7; i++) calendarDays.set(i, firstDay.plusDays(i));
        } else {
            for (int day = 1; day <= displayMonth.lengthOfMonth(); day++) calendarDays.set(firstCellIndex + day - 1, displayMonth.atDay(day));
        }

        YearMonth previousMonth = displayMonth.minusMonths(1);
        YearMonth nextMonth = displayMonth.plusMonths(1);

        model.addAttribute("displayYear", displayMonth.getYear());
        model.addAttribute("displayMonth", displayMonth.getMonthValue());
        model.addAttribute("weekly", weekly);
        model.addAttribute("previousDate", (weekly ? firstDay.minusDays(7) : firstDay).toString());
        model.addAttribute("nextDate", (weekly ? firstDay.plusDays(7) : firstDay).toString());
        model.addAttribute("periodLabel", weekly ? firstDay + " ～ " + lastDay : displayMonth.getYear() + "年" + displayMonth.getMonthValue() + "月");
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
