package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class SchedulingService {
    public record Conflict(BigInteger id,String name,LocalDateTime startsAt,LocalDateTime endsAt,long version) {}
    public static class ConfirmationRequired extends RuntimeException {
        public final List<Conflict> conflicts;public final String revision;
        ConfirmationRequired(List<Conflict> conflicts,String revision){super("時間帯の重複を確認し、登録する場合は確認欄を選んでください。");this.conflicts=conflicts;this.revision=revision;}
    }
    private final JdbcTemplate jdbc;
    public SchedulingService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public List<Conflict> conflicts(Todo todo){
        if(todo.getStartsAt()==null||todo.getEndsAt()==null)return List.of();
        return jdbc.query("""
            SELECT todo_id,task_name,starts_at,ends_at,change_version FROM todos
            WHERE owner_id=? AND deleted_at IS NULL AND starts_at<? AND ends_at>?
              AND (? IS NULL OR todo_id<>?) ORDER BY starts_at,todo_id LIMIT 50
            """,(r,n)->new Conflict(r.getBigDecimal(1).toBigInteger(),r.getString(2),r.getTimestamp(3).toLocalDateTime(),r.getTimestamp(4).toLocalDateTime(),r.getLong(5)),AccountScope.id(),todo.getEndsAt(),todo.getStartsAt(),todo.getTodoId(),todo.getTodoId());
    }
    public String revision(Todo todo,List<Conflict> conflicts){return EditToken.from(todo.getStartsAt(),todo.getEndsAt(),conflicts);}
    public void requireConfirmation(Todo todo,boolean acknowledged,String revision){
        if(!todo.isValidSchedule())throw new IllegalArgumentException("予定の開始・終了日時を確認してください。");
        var conflicts=conflicts(todo);String expected=revision(todo,conflicts);
        if(!conflicts.isEmpty()&&(!acknowledged||!expected.equals(revision)))throw new ConfirmationRequired(conflicts,expected);
    }
}
