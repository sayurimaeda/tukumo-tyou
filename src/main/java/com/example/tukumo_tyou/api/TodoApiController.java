package com.example.tukumo_tyou.api;

import java.util.List;
import java.util.ArrayList;
import java.math.BigInteger;
import java.net.URI;
import java.time.LocalDate;

import jakarta.validation.Valid;
import com.example.tukumo_tyou.TodoService;
import com.example.tukumo_tyou.Todo;
import com.example.tukumo_tyou.AppSettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TodoApiController {

    private final TodoService todoService;
    private final AppSettingsService settingsService;

    public TodoApiController(TodoService todoService, AppSettingsService settingsService) {
        this.todoService = todoService;
        this.settingsService = settingsService;
    }

    @GetMapping("/api/todos")
    public List<TodoDto> getTodos(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "order", required = false) String order,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String effectiveKeyword = keyword == null ? "" : keyword;
        String effectiveOrder = "desc".equalsIgnoreCase(order) ? "desc" : "asc";

        return todoService.search(effectiveKeyword, effectiveOrder, from, to)
                .stream()
                .map(TodoDto::from)
                .toList();
    }

    @GetMapping("/api/todos/{id}")
    public ResponseEntity<?> getTodo(@PathVariable BigInteger id) {
        Todo todo = todoService.findById(id);
        if (todo == null) {
            return notFound(id);
        }
        return ResponseEntity.ok(TodoDto.from(todo));
    }

    @PostMapping("/api/todos")
    public ResponseEntity<?> createTodo(@Valid @RequestBody TodoRequest request, BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return badRequest(bindingResult, "/api/todos");
        }
        Todo todo = request.toTodo();
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        todo.setProgressStatus(settingsService.load().settings().initialProgress());
        int insertedRows = todoService.createScheduled(todo,Boolean.TRUE.equals(request.acknowledgeOverlap()),request.overlapRevision());
        if (insertedRows == 0 || todo.getTodoId() == null) {
            return ResponseEntity.internalServerError().body(problem(
                    "Internal Server Error", 500, "ToDoを登録できませんでした", "/api/todos"));
        }
        Todo created = todoService.findById(todo.getTodoId());
        if (created == null) {
            return ResponseEntity.internalServerError().body(problem(
                    "Internal Server Error", 500, "登録したToDoを取得できませんでした", "/api/todos"));
        }
        return ResponseEntity.created(URI.create("/api/todos/" + todo.getTodoId()))
                .body(TodoDto.from(created));
    }

    @PutMapping("/api/todos/{id}")
    public ResponseEntity<?> updateTodo(@PathVariable BigInteger id,
                                        @Valid @RequestBody TodoRequest request,
                                        BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return badRequest(bindingResult, "/api/todos/" + id);
        }
        Todo existing = todoService.findById(id);
        if (existing == null) {
            return notFound(id);
        }
        Todo todo = request.toTodo();
        todo.setTodoId(id);
        if(request.startsAt()==null&&request.endsAt()==null&&!Boolean.TRUE.equals(request.clearSchedule())){todo.setStartsAt(existing.getStartsAt());todo.setEndsAt(existing.getEndsAt());}
        if (todo.getDetailMemo() == null) todo.setDetailMemo(existing.getDetailMemo());
        if (todo.getDaily() == null) todo.setDaily(existing.getDaily());
        if (todo.getProgressStatus() == null) todo.setProgressStatus(existing.getProgressStatus());
        if(request.editRevision()==null||request.editRevision().isBlank())return ResponseEntity.status(409).body(problem("Conflict",409,"最新のeditRevisionを指定してください。GETで取得してから更新してください。","/api/todos/"+id));
        int updatedRows = todoService.updateScheduled(todo,request.editRevision(),settingsService.load().settings(),Boolean.TRUE.equals(request.acknowledgeOverlap()),request.overlapRevision());
        if(updatedRows==TodoService.STALE)return ResponseEntity.status(409).body(problem("Conflict",409,"別端末で更新されました。再取得してください。","/api/todos/"+id));
        if (updatedRows == 0) {
            return notFound(id);
        }
        Todo updated = todoService.findById(id);
        if (updated == null) {
            return notFound(id);
        }
        return ResponseEntity.ok(TodoDto.from(updated));
    }

    @DeleteMapping("/api/todos/{id}")
    public ResponseEntity<?> deleteTodo(@PathVariable BigInteger id) {
        if (todoService.findById(id) == null) {
            return notFound(id);
        }
        if (todoService.delete(id) == 0) {
            return notFound(id);
        }
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<ApiProblem> notFound(BigInteger id) {
        String instance = "/api/todos/" + id;
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(problem("Not Found", 404, "指定したToDoが見つかりません", instance));
    }

    private ApiProblem problem(String title, int status, String detail, String instance) {
        return new ApiProblem("about:blank", title, status, detail, instance);
    }

    private ResponseEntity<ApiValidationProblem> badRequest(BindingResult bindingResult, String instance) {
        List<ApiFieldError> errors = new ArrayList<>();
        for (FieldError error : bindingResult.getFieldErrors()) {
            errors.add(new ApiFieldError(error.getField(), error.getDefaultMessage()));
        }
        ApiValidationProblem body = new ApiValidationProblem(
                "about:blank", "Bad Request", 400, "入力に誤りがあります", instance, errors);
        return ResponseEntity.badRequest().body(body);
    }

    private record ApiProblem(String type, String title, int status, String detail, String instance) {
    }
    @org.springframework.web.bind.annotation.ExceptionHandler(com.example.tukumo_tyou.SchedulingService.ConfirmationRequired.class)
    ResponseEntity<?> scheduleConflict(com.example.tukumo_tyou.SchedulingService.ConfirmationRequired ex){return ResponseEntity.status(409).body(java.util.Map.of("detail",ex.getMessage(),"conflicts",ex.conflicts,"overlapRevision",ex.revision));}

    private record ApiValidationProblem(String type, String title, int status, String detail,
                                        String instance, List<ApiFieldError> errors) {
    }

    private record ApiFieldError(String field, String message) {
    }
}
