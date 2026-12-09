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
                deletedAt, createdAt, updatedAt, completedAt);
    }
}
