package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Clock;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class TodoService {
    public static final int STALE = -1;

    private final TodoMapper todoMapper;
    @org.springframework.beans.factory.annotation.Autowired private GenreService genres;
    private OperationJournal journal;
    private final Clock clock;
    public record Filters(String genre, String site, String frequency) {
        static Filters from(jakarta.servlet.http.HttpServletRequest request) {
            if (request==null) return new Filters("","","");
            return new Filters(java.util.Objects.toString(request.getParameter("genre"),""),
                    java.util.Objects.toString(request.getParameter("site"),""),
                    java.util.Objects.toString(request.getParameter("frequency"),""));
        }
    }

    private void validateDetails(Todo todo) {
        if (todo.getGenreId()!=null) todo.setGenreId(genres.owned(todo.getGenreId()));
        if (!todo.isValidPeriod()) throw new IllegalArgumentException("作業期間を確認してください。");
    }
    @org.springframework.beans.factory.annotation.Autowired
    private SchedulingService scheduling;

    @org.springframework.beans.factory.annotation.Autowired
    public TodoService(TodoMapper todoMapper, OperationJournal journal, Clock clock) {
        this.todoMapper = todoMapper;
        this.journal = journal;
        this.clock = clock;
    }

    public TodoService(TodoMapper todoMapper, OperationJournal journal) {
        this(todoMapper, journal, Clock.system(ZoneId.of("Asia/Tokyo")));
    }

    public TodoService(TodoMapper todoMapper) {
        this.todoMapper = todoMapper;
        this.clock = Clock.system(ZoneId.of("Asia/Tokyo"));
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
        return searchPage(keyword,order,status,today,requestedPage,null);
    }

    public TodoPage searchPage(String keyword, String order, String status, LocalDate today, int requestedPage, Filters filters) {
        long total = todoMapper.countPage(keyword, status, today,filters);
        int totalPages = (int) Math.max(1, (total + 9) / 10);
        int page = Math.max(1, Math.min(requestedPage, totalPages));
        List<Todo> rows = todoMapper.searchList(keyword, order, status, today, filters, (page - 1) * 10, 10);
        return new TodoPage(rows, total, page, totalPages);
    }

    List<Todo> searchForExport(ListQuery query) { return searchForExport(query,null); }
    List<Todo> searchForExport(ListQuery query, Filters filters) {
        return todoMapper.searchList(query.keyword(), query.order(), query.status(), query.today(), filters, null, null);
    }

    @Transactional
    void setPinned(BigInteger id, boolean pinned) {
        todoMapper.lockOwner(AccountScope.id());
        Todo before = todoMapper.lockById(id, AccountScope.id());
        todoMapper.setPinned(id, pinned);
        record("PIN", before, id);
    }

    private LocalDateTime tokyoNow() { return LocalDateTime.now(clock); }

    public Todo findById(BigInteger id) {
        return todoMapper.findById(id);
    }

    @Transactional public int updateRevision(Todo draft,String revision){
        todoMapper.lockOwner(AccountScope.id());Todo current=todoMapper.lockById(draft.getTodoId(),AccountScope.id());
        if(current==null||!current.editToken().equals(revision))throw new IllegalArgumentException("別の操作で更新されました。再取得してください。");
        draft.setGenreId(current.getGenreId());
        draft.setWorkEnd(current.getWorkEnd());
        return update(draft);
    }

    @Transactional
    public int create(Todo todo) {
        todoMapper.lockOwner(AccountScope.id());
        if(!todo.isValidSchedule())throw new IllegalArgumentException("予定の開始・終了日時を確認してください。");
        validateDetails(todo);
        int affectedRows = todoMapper.insert(todo);
        if (affectedRows > 0) {
            log.info("ToDo登録完了：ID={}", todo.getTodoId());
        }
        if (affectedRows > 0) record("CREATE", null, todo.getTodoId());
        return affectedRows;
    }

    @Transactional
    public int update(Todo todo) {
        todoMapper.lockOwner(AccountScope.id());
        if(!todo.isValidSchedule())throw new IllegalArgumentException("予定の開始・終了日時を確認してください。");
        Todo before = todoMapper.lockById(todo.getTodoId(), AccountScope.id());
        if (todo.getDetailMemo() == null && before != null) todo.setDetailMemo(before.getDetailMemo());
        validateDetails(todo);
        int affectedRows = todoMapper.update(todo, tokyoNow());
        if (affectedRows > 0) {
            log.info("ToDo編集完了：ID={}", todo.getTodoId());
        }
        if (affectedRows > 0) record(isOnlyDeadlineChange(before,todo) ? "DUE" : "EDIT", before, todo.getTodoId());
        return affectedRows;
    }

    private boolean isOnlyDeadlineChange(Todo before,Todo after) {
        return before!=null && !java.util.Objects.equals(before.getDueDate(),after.getDueDate())
            && java.util.Objects.equals(before.getTaskName(),after.getTaskName())
            && java.util.Objects.equals(before.getDetailMemo(),after.getDetailMemo())
            && java.util.Objects.equals(before.getGenreId(),after.getGenreId())
            && java.util.Objects.equals(before.getWorkEnd(),after.getWorkEnd())
            && java.util.Objects.equals(before.getScheduledDate(),after.getScheduledDate())
            && java.util.Objects.equals(before.getDaily(),after.getDaily())
            && java.util.Objects.equals(before.getStartsAt(),after.getStartsAt())&&java.util.Objects.equals(before.getEndsAt(),after.getEndsAt())
            && java.util.Objects.equals(before.getProgressStatus(),after.getProgressStatus());
    }

    @Transactional
    public int delete(BigInteger id) {
        todoMapper.lockOwner(AccountScope.id());
        Todo before = todoMapper.lockById(id, AccountScope.id());
        LocalDateTime trashedAt = tokyoNow();
        int affectedRows = todoMapper.moveToTrash(id, trashedAt, trashedAt.plusDays(30));
        if (affectedRows > 0) {
            log.info("ToDoゴミ箱移動完了：ID={}", id);
        }
        if (affectedRows > 0) record("TRASH", before, id);
        return affectedRows;
    }

    public List<Todo> findTrash() { return todoMapper.findTrash(); }
    public long countForBackup(){return todoMapper.countForBackup(AccountScope.id());}
    @Transactional
    public int restore(BigInteger id) { todoMapper.lockOwner(AccountScope.id()); Todo before=todoMapper.lockById(id,AccountScope.id()); int n=todoMapper.restore(id,tokyoNow()); if(n>0)record("RESTORE",before,id); return n; }
    @Transactional
    public int permanentlyDelete(BigInteger id) { todoMapper.lockOwner(AccountScope.id()); return todoMapper.permanentlyDelete(id); }
    @Transactional
    public int updateTrash(Todo todo) { todoMapper.lockOwner(AccountScope.id()); if(!todo.isValidSchedule())throw new IllegalArgumentException("予定の開始・終了日時を確認してください。"); Todo before=todoMapper.lockById(todo.getTodoId(),AccountScope.id()); if(todo.getDetailMemo()==null && before!=null)todo.setDetailMemo(before.getDetailMemo()); if(before!=null){todo.setWorkEnd(before.getWorkEnd());validateDetails(todo);} int n=todoMapper.updateTrash(todo, tokyoNow()); if(n>0)record("EDIT",before,todo.getTodoId()); return n; }
    @Transactional
    public int updateProgress(BigInteger id, String status) { todoMapper.lockOwner(AccountScope.id()); Todo before=todoMapper.lockById(id,AccountScope.id()); int n=todoMapper.updateProgress(id, status, tokyoNow()); if(n>0)record("PROGRESS",before,id); return n; }

    private void record(String kind, Todo before, BigInteger id) {
        if(journal==null)return;
        Todo after=todoMapper.lockById(id,AccountScope.id());
        if(after!=null)journal.record(kind,before,after);
    }

    @Transactional
    public int updateFromForm(Todo draft, String revision, AppSettings settings, boolean trash) {
        todoMapper.lockOwner(AccountScope.id());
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
        todoMapper.lockOwner(AccountScope.id());
        if (revision != null) {
            Todo current = todoMapper.lockById(id, AccountScope.id());
            if (current == null || !revision.equals(current.editToken())) return STALE;
        }
        return updateProgress(id, status);
    }
    @Transactional public int createScheduled(Todo todo,boolean ack,String revision){todoMapper.lockOwner(AccountScope.id());todo.setTodoId(null);scheduling.requireConfirmation(todo,ack,revision);return create(todo);}
    @Transactional public int updateScheduled(Todo todo,String editRevision,AppSettings settings,boolean ack,String overlapRevision){
        todoMapper.lockOwner(AccountScope.id());Todo current=todoMapper.lockById(todo.getTodoId(),AccountScope.id());
        if(current==null||current.getDeletedAt()!=null)return 0;if(editRevision!=null&&!current.editToken().equals(editRevision))return STALE;
        scheduling.requireConfirmation(todo,ack,overlapRevision);return updateFromForm(todo,editRevision,settings,false);
    }
}
