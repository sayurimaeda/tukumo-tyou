package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperationJournal {
    public static String label(String kind){return switch(kind){case "CREATE"->"登録";case "EDIT"->"編集";case "PROGRESS"->"進捗変更";case "DUE"->"期限変更";case "PIN"->"印の変更";case "TRASH"->"忘れ処へ移動";case "RESTORE"->"復元";case "UNDO"->"変更取り消し";default->kind;};}
    private final JdbcTemplate jdbc;
    private final TodoMapper mapper;
    private static final ThreadLocal<String> BATCH=new ThreadLocal<>();
    static void batch(Runnable work){String previous=BATCH.get();BATCH.set(java.util.UUID.randomUUID().toString());try{work.run();}finally{if(previous==null)BATCH.remove();else BATCH.set(previous);}}
    public OperationJournal(JdbcTemplate jdbc, TodoMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }
    public record Entry(long id, BigInteger todoId, String taskName, String kind, LocalDateTime time, boolean undone,String before,String after,String batchId,boolean canUndo,String reason,String targetUrl) {
        public String label(){return switch(kind){case "CREATE"->"登録";case "EDIT"->"編集";case "PROGRESS"->"進捗変更";case "DUE"->"期限変更";case "PIN"->"印の変更";case "TRASH"->"忘れ処へ移動";case "RESTORE"->"復元";case "UNDO"->"変更取り消し";default->kind;};}
    }

    void record(String kind, Todo before, Todo after) {
        jdbc.update("""
            INSERT INTO todo_operation_history(owner_id,todo_id,operation_kind,operated_at,
              before_status,before_due,before_completed,before_pinned,after_token,after_status,after_due,after_completed,after_pinned,snapshot_name,batch_id)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, AccountScope.id(), after.getTodoId(), kind, LocalDateTime.now(ZoneId.of("Asia/Tokyo")),
            before == null ? null : before.getProgressStatus(), before == null ? null : before.getDueDate(),
            before == null ? null : before.getCompletedAt(), before == null ? null : before.isPinned(), after.editToken(),after.getProgressStatus(),after.getDueDate(),after.getCompletedAt(),after.isPinned(),after.getTaskName(),BATCH.get());
    }

    public List<Entry> recent() {
        return recent(null,null,null);
    }
    public List<Entry> recent(String kind,LocalDate from,LocalDate to) {
        if(kind!=null&&!kind.isBlank()&&!List.of("CREATE","EDIT","PROGRESS","DUE","PIN","TRASH","RESTORE","UNDO").contains(kind))throw new IllegalArgumentException("履歴の操作種類を確認してください。");
        if(from!=null&&to!=null&&from.isAfter(to))throw new IllegalArgumentException("履歴の開始日と終了日を確認してください。");
        String sql="""
            SELECT h.*,t.task_name
            FROM todo_operation_history h JOIN todos t ON t.todo_id=h.todo_id AND t.owner_id=h.owner_id
            WHERE h.owner_id=?
            """;
        var args=new java.util.ArrayList<Object>();args.add(AccountScope.id());
        if(kind!=null&&!kind.isBlank()){sql+=" AND h.operation_kind=?";args.add(kind);}
        if(from!=null){sql+=" AND h.operated_at>=?";args.add(from.atStartOfDay());}
        if(to!=null){sql+=" AND h.operated_at<?";args.add(to.plusDays(1).atStartOfDay());}
        sql+=" ORDER BY h.operation_id DESC LIMIT 100";
        return jdbc.query(sql,(r,n)->{
            BigInteger id=r.getBigDecimal("todo_id").toBigInteger();Todo current=mapper.findById(id);
            String type=r.getString("operation_kind");boolean undone=r.getBoolean("undone");
            String reason=!List.of("PROGRESS","DUE","PIN").contains(type)?"この種類は取り消し対象外です。":undone?"取り消し済みです。":current==null?"対象は忘れ処にあるか参照できません。":!current.editToken().equals(r.getString("after_token"))?"後続の変更があるため取り消せません。":"";
            String before=summary(r.getString("before_status"),r.getObject("before_due"),r.getObject("before_completed"),r.getObject("before_pinned"));
            String after=summary(r.getString("after_status"),r.getObject("after_due"),r.getObject("after_completed"),r.getObject("after_pinned"));
            String name=r.getString("snapshot_name");
            return new Entry(r.getLong("operation_id"),id,name==null?r.getString("task_name"):name,type,r.getTimestamp("operated_at").toLocalDateTime(),undone,before,after,r.getString("batch_id"),reason.isEmpty(),reason,current==null?"/trash/"+id:"/todos/"+id+"/edit");
        },args.toArray());
    }
    private static String summary(String status,Object due,Object completed,Object pinned){if(status==null)return "記録なし（登録前または旧履歴）";String label=switch(status){case "COMPLETED"->"完了";case "IN_PROGRESS"->"進行中";case "NOT_COMPLETED"->"未完了";default->"未着手";};return label+"／期限："+(due==null?"なし":due)+"／完了日時："+(completed==null?"なし":completed)+"／印："+((Boolean.TRUE.equals(pinned)||pinned instanceof Number n&&n.intValue()!=0)?"あり":"なし");}

    @Transactional
    public void undo(long operationId) {
        mapper.lockOwner(AccountScope.id());
        // All mutation paths lock the todo first. Read its ID before acquiring locks in the same order.
        var ids = jdbc.query("SELECT todo_id FROM todo_operation_history WHERE owner_id=? AND operation_id=?",
                (r,n)->r.getBigDecimal(1).toBigInteger(), AccountScope.id(), operationId);
        if (ids.isEmpty()) throw new IllegalArgumentException("取り消し対象がありません。");
        Todo current = mapper.lockById(ids.getFirst(), AccountScope.id());
        var rows = jdbc.queryForList("SELECT * FROM todo_operation_history WHERE owner_id=? AND operation_id=? FOR UPDATE",
                AccountScope.id(), operationId);
        if (current == null || current.getDeletedAt()!=null || rows.isEmpty()) throw new IllegalArgumentException("対象を確認できません。");
        var row = rows.getFirst();
        String kind = row.get("operation_kind").toString();
        if (!List.of("PROGRESS","DUE","PIN").contains(kind) || Boolean.TRUE.equals(row.get("undone"))
                || !current.editToken().equals(row.get("after_token"))) {
            throw new IllegalArgumentException("別の変更があるか、取り消し対象外です。最新の内容を確認してください。");
        }
        mapper.restoreState(current.getTodoId(),AccountScope.id(),(String)row.get("before_status"),row.get("before_due"),row.get("before_completed"),row.get("before_pinned"));
        jdbc.update("UPDATE todo_operation_history SET undone=TRUE WHERE owner_id=? AND operation_id=?",AccountScope.id(),operationId);
        record("UNDO",current,mapper.lockById(current.getTodoId(),AccountScope.id()));
    }
}
