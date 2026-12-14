package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BulkTodoService {
    private final TodoMapper mapper;
    private final TodoService todos;
    public BulkTodoService(TodoMapper mapper, TodoService todos) {this.mapper=mapper;this.todos=todos;}
    public record Change(BigInteger id,String name,String revision,LocalDate before,LocalDate after) {}
    public record Plan(long owner,String action,List<Change> changes) {
        public String label(){return switch(action){case "PIN"->"印付け";case "UNPIN"->"印解除";case "TRASH"->"忘れ処へ移動";case "DATE","SHIFT"->"期限変更";case "COMPLETED"->"完了";case "IN_PROGRESS"->"進行中";case "NOT_COMPLETED"->"未完了";default->"未着手";};}
    }

    public Plan preview(List<String> selected,String action,LocalDate date,Integer days,AppSettings settings) {
        if(selected==null || selected.isEmpty() || selected.size()>10)throw new IllegalArgumentException("表示中ページから1〜10件を選択してください。");
        if(!Set.of("COMPLETED","NOT_COMPLETED","NOT_STARTED","IN_PROGRESS","PIN","UNPIN","TRASH","DATE","SHIFT").contains(action))throw new IllegalArgumentException("操作を選択してください。");
        if(Set.of("COMPLETED","NOT_COMPLETED","NOT_STARTED","IN_PROGRESS").contains(action) && !settings.acceptsProgress(action))throw new IllegalArgumentException("現在の管理方式で選べない状態です。");
        if("DATE".equals(action) && date==null)throw new IllegalArgumentException("変更先の日付が必要です。");
        if("SHIFT".equals(action) && (days==null || days==0 || Math.abs((long)days)>365))throw new IllegalArgumentException("前倒しは負数、延期は正数で1〜365日を指定してください。");
        var changes=new ArrayList<Change>(); var ids=new HashSet<BigInteger>();
        for(String value:selected) {
            String[] parts=value.split(":",2);
            if(parts.length!=2)throw new IllegalArgumentException("選択内容を開き直してください。");
            BigInteger id=new BigInteger(parts[0]);
            Todo current=mapper.findById(id);
            if(!ids.add(id)||current==null||!current.editToken().equals(parts[1]))throw new IllegalArgumentException("対象が更新されたか見つかりません。選び直してください。");
            LocalDate after=current.getDueDate();
            if("DATE".equals(action)||"SHIFT".equals(action)) {
                if(Boolean.TRUE.equals(current.getDaily())||after==null)throw new IllegalArgumentException("期限変更は期限のある通常のお務めだけを選んでください。");
                after="DATE".equals(action)?date:after.plusDays(days);
                if(after.getYear()<1||after.getYear()>9999)throw new IllegalArgumentException("日付が範囲外です。");
            }
            changes.add(new Change(id,current.getTaskName(),current.editToken(),current.getDueDate(),after));
        }
        changes.sort(Comparator.comparing(Change::id));
        return new Plan(AccountScope.id(),action,List.copyOf(changes));
    }

    @Transactional
    public void apply(Plan plan,AppSettings settings) {
        if(plan.owner()!=AccountScope.id())throw new IllegalArgumentException("確認内容の利用者が異なります。");
        mapper.lockOwner(AccountScope.id());
        for(Change change:plan.changes()) {
            Todo current=mapper.lockById(change.id(),AccountScope.id());
            if(current==null||current.getDeletedAt()!=null||!current.editToken().equals(change.revision()))throw new IllegalArgumentException("別端末で更新されました。全件を変更せず中止しました。");
        }
        OperationJournal.batch(()->{
        for(Change change:plan.changes()) {
            Todo current=mapper.lockById(change.id(),AccountScope.id());
            switch(plan.action()) {
                case "PIN" -> todos.setPinned(change.id(),true);
                case "UNPIN" -> todos.setPinned(change.id(),false);
                case "TRASH" -> todos.delete(change.id());
                case "DATE", "SHIFT" -> { current.setDueDate(change.after()); todos.update(current); }
                default -> {if(!settings.acceptsProgress(plan.action()))throw new IllegalArgumentException("進捗方式が変わりました。選び直してください。"); todos.updateProgress(change.id(),plan.action());}
            }
        }
        });
    }
}
