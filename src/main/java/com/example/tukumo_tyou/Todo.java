package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

@Data
public class Todo {
    private static final DateTimeFormatter DEADLINE_FORMAT = DateTimeFormatter.ofPattern("yyyy年MM月dd日");

    private BigInteger todoId;

    @NotBlank(message = "お務め名を入力してください")
    @Size(max = 255, message = "お務め名は255文字以内で入力してください")
    private String taskName;

    @Size(max = 2000, message = "詳細メモは2000文字以内で入力してください")
    private String detailMemo;
    private long changeVersion;
    @DateTimeFormat(iso=DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime startsAt;
    @DateTimeFormat(iso=DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime endsAt;
    @jakarta.validation.constraints.AssertTrue(message="予定の開始・終了は両方指定し、開始より後に終了してください（日本時間）。")
    public boolean isValidSchedule(){return startsAt==null&&endsAt==null||startsAt!=null&&endsAt!=null&&startsAt.isBefore(endsAt)&&startsAt.getYear()>=1&&endsAt.getYear()<=9999;}
    public boolean occursOn(LocalDate date){return startsAt!=null&&endsAt!=null&&!date.isBefore(startsAt.toLocalDate())&&date.atStartOfDay().isBefore(endsAt);}

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate scheduledDate;

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate dueDate;

    private Boolean daily;
    private boolean pinned;
    private String progressStatus;
    private LocalDateTime deletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime completedAt;

    public String frequencyLabel() {
        if (Boolean.TRUE.equals(daily)) return "毎日";
        return dueDate == null ? "期限なし" : dueDate.format(DEADLINE_FORMAT);
    }

    public String editToken() {
        return EditToken.from(todoId, taskName, scheduledDate, dueDate, daily, progressStatus,
                deletedAt, createdAt, updatedAt, completedAt, detailMemo, pinned, changeVersion,startsAt,endsAt);
    }
}
