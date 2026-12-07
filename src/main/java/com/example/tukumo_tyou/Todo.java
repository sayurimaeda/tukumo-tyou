package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

@Data
public class Todo {

    private BigInteger todoId;

    @NotBlank(message = "タスク名を入力してください")
    @Size(max = 255, message = "タスク名は255文字以内で入力してください")
    private String taskName;

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate scheduledDate;

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate dueDate;

    private Boolean daily;
    private String progressStatus;
    private LocalDateTime deletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime completedAt;
}
