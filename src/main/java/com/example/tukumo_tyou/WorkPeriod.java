package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.example.tukumo_tyou.api.HolidayClient;

@Service
public class WorkPeriod {
    private final HolidayClient holidays;
    WorkPeriod(HolidayClient holidays) { this.holidays = holidays; }

    public record Estimate(LocalDate end, boolean startsOnDayOff) {}

    static void validate(Integer days, String method, String memo) {
        if (days != null && (days < 1 || days > 3660) || memo != null && memo.length()>2000
                || method != null && !"WORK".equals(method) && !"CALENDAR".equals(method))
            throw new IllegalArgumentException("日数は1〜3660日、メモは2000文字以内で、計算方法を選んでください。");
    }

    public Estimate calculate(LocalDate start, int days, String method, AppSettings settings) {
        validate(days,method,null);
        if (start == null || start.getYear()<1000 || start.getYear()>9999)
            throw new IllegalArgumentException("作業開始日を指定してください。");
        boolean work = "WORK".equals(method);
        Map<String,String> off = Map.of();
        if (work && settings.holidaysOff()) {
            try { off = holidays.getHolidays(start, start.plusDays(36600)); }
            catch (RuntimeException unavailable) {
                throw new IllegalArgumentException("祝日を取得できません。勤務日での計算は後でお試しください。");
            }
        }
        boolean skipped = work && !settings.worksOn(start,off.containsKey(start.toString()));
        LocalDate date = start;
        for (int offset=0; offset<36600 && date.getYear()<=9999; offset++,date=date.plusDays(1)) {
            if ((!work || settings.worksOn(date,off.containsKey(date.toString()))) && --days==0)
                return new Estimate(date,skipped);
        }
        throw new IllegalArgumentException("計算範囲内に必要な勤務日がありません。勤務曜日・例外設定と日数を確認してください。");
    }
}
