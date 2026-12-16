package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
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
        boolean timeDay = "time-day".equals(view);
        boolean timeWeek = "time-week".equals(view);
        boolean timed = timeDay || timeWeek;
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Tokyo"));
        LocalDate anchorDate = date == null ? today : date;
        YearMonth currentMonth = YearMonth.from(today);
        YearMonth selectedMonth = year != null || month != null
                ? YearMonth.of(year == null ? currentMonth.getYear() : year,
                        month == null ? currentMonth.getMonthValue() : month)
                : weekly && date != null ? YearMonth.from(date) : currentMonth;
        YearMonth displayMonth = selectedMonth;
        LocalDate firstDay = (weekly || timeWeek)
                ? anchorDate.minusDays(anchorDate.getDayOfWeek().getValue() % 7)
                : displayMonth.atDay(1);
        if(timeDay) firstDay=anchorDate;
        LocalDate lastDay = (weekly || timeWeek) ? firstDay.plusDays(6) : (timeDay ? firstDay : displayMonth.atEndOfMonth());
        int firstCellIndex = firstDay.getDayOfWeek().getValue() % 7;
        List<LocalDate> calendarDays = new ArrayList<>(Collections.nCopies((weekly || timeWeek) ? 7 : timeDay ? 1 : 42, null));
        if (weekly || timeWeek) {
            for (int i = 0; i < 7; i++) calendarDays.set(i, firstDay.plusDays(i));
        } else if(timeDay) {
            calendarDays.set(0,firstDay);
        } else {
            for (int day = 1; day <= displayMonth.lengthOfMonth(); day++) calendarDays.set(firstCellIndex + day - 1, displayMonth.atDay(day));
        }

        YearMonth previousMonth = displayMonth.minusMonths(1);
        YearMonth nextMonth = displayMonth.plusMonths(1);

        model.addAttribute("displayYear", displayMonth.getYear());
        model.addAttribute("displayMonth", displayMonth.getMonthValue());
        model.addAttribute("weekly", weekly);
        model.addAttribute("timeGrid",timed);
        model.addAttribute("timeWeekly",timeWeek);
        model.addAttribute("previousDate", (timeDay ? firstDay.minusDays(1) : (weekly || timeWeek ? firstDay.minusDays(7) : firstDay)).toString());
        model.addAttribute("nextDate", (timeDay ? firstDay.plusDays(1) : (weekly || timeWeek ? firstDay.plusDays(7) : firstDay)).toString());
        model.addAttribute("periodLabel", weekly || timeWeek ? firstDay + " ～ " + lastDay : timeDay ? firstDay.toString() : displayMonth.getYear() + "年" + displayMonth.getMonthValue() + "月");
        model.addAttribute("firstDay", firstDay);
        model.addAttribute("lastDay", lastDay);
        model.addAttribute("calendarView", timed ? (timeWeek ? "time-week" : "time-day") : (weekly ? "week" : "month"));
        model.addAttribute("calendarSwitchDate", timed || weekly ? anchorDate
                : (YearMonth.from(today).equals(displayMonth) ? today : firstDay));
        model.addAttribute("calendarDays", calendarDays);
        model.addAttribute("previousYear", previousMonth.getYear());
        model.addAttribute("previousMonth", previousMonth.getMonthValue());
        model.addAttribute("nextYear", nextMonth.getYear());
        model.addAttribute("nextMonth", nextMonth.getMonthValue());
        model.addAttribute("weekdays", List.of("日", "月", "火", "水", "木", "金", "土"));
        return "calendar";
    }
}
