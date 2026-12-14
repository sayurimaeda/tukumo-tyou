package com.example.tukumo_tyou.api;

import java.time.LocalDate;

import com.example.tukumo_tyou.Todo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** APIから受け取るToDo入力データ。 */
public record TodoRequest(
        @NotBlank(message = "お務め名を入力してください")
        @Size(max = 255, message = "お務め名は255文字以内で入力してください")
        String taskName,
        LocalDate scheduledDate,
        LocalDate dueDate,
        Boolean daily,
        @Pattern(regexp = "NOT_STARTED|IN_PROGRESS|COMPLETED|NOT_COMPLETED",
                message = "入力に誤りがあります")
        String progressStatus,
        @Size(max = 2000, message = "詳細メモは2000文字以内で入力してください") String detailMemo,
        java.time.LocalDateTime startsAt,java.time.LocalDateTime endsAt,Boolean clearSchedule,
        Boolean acknowledgeOverlap,String overlapRevision,String editRevision) {
    @jakarta.validation.constraints.AssertTrue(message="予定の開始・終了を両方指定し、開始より後に終了してください。")
    public boolean isValidSchedule(){return startsAt==null&&endsAt==null||startsAt!=null&&endsAt!=null&&startsAt.isBefore(endsAt)&&startsAt.getYear()>=1&&endsAt.getYear()<=9999;}

    public Todo toTodo() {
        Todo todo = new Todo();
        todo.setTaskName(taskName);
        todo.setDetailMemo(detailMemo);
        todo.setStartsAt(startsAt);todo.setEndsAt(endsAt);
        todo.setScheduledDate(scheduledDate);
        todo.setDueDate(dueDate);
        todo.setDaily(daily);
        todo.setProgressStatus(progressStatus);
        return todo;
    }
}
