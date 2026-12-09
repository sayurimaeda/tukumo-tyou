package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class TodoService {
    public static final int STALE = -1;

    private final TodoMapper todoMapper;

    public TodoService(TodoMapper todoMapper) {
        this.todoMapper = todoMapper;
    }

    public List<Todo> search(String keyword, String order) {
        return search(keyword, order, null, null);
    }

    public List<Todo> search(String keyword, String order, LocalDate from, LocalDate to) {
        return todoMapper.search(keyword, order, from, to);
    }

    public record TodoPage(List<Todo> todos, long total, int page, int totalPages) {}

    record ListQuery(String keyword, String order, String status, LocalDate today) {
        static ListQuery from(String keyword, String order, String status, AppSettings settings) {
            return new ListQuery(keyword == null ? "" : keyword, "desc".equalsIgnoreCase(order) ? "desc" : "asc",
                    status == null || status.isBlank() ? "INCOMPLETE" : settings.progressFilter(status),
                    LocalDate.now(ZoneId.of("Asia/Tokyo")));
        }
    }

    public TodoPage searchPage(String keyword, String order, String status, LocalDate today, int requestedPage) {
        long total = todoMapper.countPage(keyword, status, today);
        int totalPages = (int) Math.max(1, (total + 9) / 10);
        int page = Math.max(1, Math.min(requestedPage, totalPages));
        List<Todo> rows = todoMapper.searchList(keyword, order, status, today, (page - 1) * 10, 10);
        return new TodoPage(rows, total, page, totalPages);
    }

    List<Todo> searchForExport(ListQuery query) {
        return todoMapper.searchList(query.keyword(), query.order(), query.status(), query.today(), null, null);
    }

    void setPinned(BigInteger id, boolean pinned) {
        todoMapper.setPinned(id, pinned);
    }

    private LocalDateTime tokyoNow() { return LocalDateTime.now(ZoneId.of("Asia/Tokyo")); }

    public Todo findById(BigInteger id) {
        return todoMapper.findById(id);
    }

    public int create(Todo todo) {
        int affectedRows = todoMapper.insert(todo);
        if (affectedRows > 0) {
            log.info("ToDo登録完了：ID={}", todo.getTodoId());
        }
        return affectedRows;
    }

    public int update(Todo todo) {
        int affectedRows = todoMapper.update(todo, tokyoNow());
        if (affectedRows > 0) {
            log.info("ToDo編集完了：ID={}", todo.getTodoId());
        }
        return affectedRows;
    }

    public int delete(BigInteger id) {
        int affectedRows = todoMapper.moveToTrash(id);
        if (affectedRows > 0) {
            log.info("ToDoゴミ箱移動完了：ID={}", id);
        }
        return affectedRows;
    }

    public List<Todo> findTrash() { return todoMapper.findTrash(); }
    public int restore(BigInteger id) { return todoMapper.restore(id); }
    public int permanentlyDelete(BigInteger id) { return todoMapper.permanentlyDelete(id); }
    public int updateTrash(Todo todo) { return todoMapper.updateTrash(todo, tokyoNow()); }
    public int updateProgress(BigInteger id, String status) { return todoMapper.updateProgress(id, status, tokyoNow()); }

    @Transactional
    public int updateFromForm(Todo draft, String revision, AppSettings settings, boolean trash) {
        Todo current = todoMapper.lockById(draft.getTodoId(), AccountScope.id());
        if (current == null || (current.getDeletedAt() != null) != trash) return revision == null ? 0 : STALE;
        if (revision != null && !revision.equals(current.editToken())) return STALE;
        if (!trash && draft.getProgressStatus().equals(settings.visibleProgress(current.getProgressStatus()))) {
            draft.setProgressStatus(current.getProgressStatus());
        }
        return trash ? updateTrash(draft) : update(draft);
    }

    @Transactional
    public int updateProgress(BigInteger id, String status, String revision) {
        if (revision != null) {
            Todo current = todoMapper.lockById(id, AccountScope.id());
            if (current == null || !revision.equals(current.editToken())) return STALE;
        }
        return updateProgress(id, status);
    }
}
