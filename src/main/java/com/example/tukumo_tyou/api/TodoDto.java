package com.example.tukumo_tyou.api;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.example.tukumo_tyou.Todo;

public record TodoDto(
        BigInteger todoId,
        String taskName,
        LocalDate scheduledDate,
        LocalDate dueDate,
        Boolean daily,
        String progressStatus,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime completedAt) {

    public static TodoDto from(Todo todo) {
        return new TodoDto(
                todo.getTodoId(),
                todo.getTaskName(),
                todo.getScheduledDate(),
                todo.getDueDate(),
                todo.getDaily(),
                todo.getProgressStatus(),
                todo.getCreatedAt(),
                todo.getUpdatedAt(),
                todo.getCompletedAt());
    }
}
