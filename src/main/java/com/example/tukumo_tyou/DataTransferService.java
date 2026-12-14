package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import jakarta.validation.Validator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DataTransferService {
    public record Task(String taskName,String detailMemo,LocalDate scheduledDate,LocalDate dueDate,Boolean daily,
        String progressStatus,LocalDateTime completedAt,boolean pinned,LocalDateTime createdAt,LocalDateTime deletedAt,LocalDateTime startsAt,LocalDateTime endsAt) {
        static Task from(Todo t){return new Task(t.getTaskName(),t.getDetailMemo(),t.getScheduledDate(),t.getDueDate(),t.getDaily(),t.getProgressStatus(),t.getCompletedAt(),t.isPinned(),t.getCreatedAt(),t.getDeletedAt(),t.getStartsAt(),t.getEndsAt());}
        Todo todo(){Todo t=new Todo();t.setTaskName(taskName);t.setDetailMemo(detailMemo);t.setScheduledDate(scheduledDate);t.setDueDate(dueDate);t.setDaily(Boolean.TRUE.equals(daily));t.setProgressStatus(progressStatus);t.setStartsAt(startsAt);t.setEndsAt(endsAt);return t;}
    }
    public record Template(String name,List<TodoTemplate.Item> items) {}
    public record RepeatData(String name,String memo,String mode,int mask,int day,LocalDate start,LocalDate end,boolean active,boolean respectWork,String missingDay,List<LocalDate> generatedDates){
        RepeatService.Rule rule(){return new RepeatService.Rule(0,name,memo,mode,mask,day,start,end,active,respectWork,missingDay,0);}
    }
    public record Backup(int version,List<Task> tasks,List<Template> templates,AppSettings settings,ButtonStyle buttonStyle,SharedPreferences preferences,List<RepeatData> rules) {
        public Backup(int version,List<Task> tasks,List<Template> templates,AppSettings settings,ButtonStyle buttonStyle,SharedPreferences preferences){this(version,tasks,templates,settings,buttonStyle,preferences,null);}
    }
    public record ImportPlan(long owner,Backup data,String settingsRevision,boolean csv,String fileHash,List<String> duplicates,boolean alreadyRestored) {}
    public record Result(int tasks,int templates,int rules,boolean settings) {}
    private final TodoService todos;
    private final TemplateService templates;
    private final AppSettingsService settings;
    private final JdbcTemplate jdbc;
    private final Validator validator;
    private final TodoMapper mapper;
    private final RepeatService repeats;
    private final JsonMapper json=JsonMapper.builder().build();
    public DataTransferService(TodoService todos,TemplateService templates,AppSettingsService settings,JdbcTemplate jdbc,Validator validator,TodoMapper mapper,RepeatService repeats){this.todos=todos;this.templates=templates;this.settings=settings;this.jdbc=jdbc;this.validator=validator;this.mapper=mapper;this.repeats=repeats;}

    @Transactional(readOnly=true)
    public byte[] exportBackup(){
        if(todos.countForBackup()>1000)throw new IllegalArgumentException("バックアップ試作上限はお務め1000件です。既存データは変更していません。");
        var all=new ArrayList<>(todos.search("","asc"));all.addAll(todos.findTrash());
        var loaded=settings.load();
        var ruleData=repeats.rules().stream().map(r->new RepeatData(r.name(),r.memo(),r.mode(),r.mask(),r.day(),r.start(),r.end(),r.active(),r.respectWork(),r.missingDay(),jdbc.query("SELECT occurrence_date FROM todo_repeat_occurrence WHERE rule_id=? ORDER BY occurrence_date",(row,n)->row.getDate(1).toLocalDate(),r.id()))).toList();
        var backup=new Backup(3,all.stream().map(Task::from).toList(),templates.findAll().stream().map(t->new Template(t.getTemplateName(),t.getItems())).toList(),
            loaded.settings(),loaded.buttonStyle(),settings.sharedView(loaded).preferences(),ruleData);
        byte[] bytes=json.writeValueAsBytes(backup);
        if(bytes.length>1048576||backup.tasks().size()>1000||backup.templates().size()>100||backup.templates().stream().mapToInt(t->t.items().size()).sum()>1000)throw new IllegalArgumentException("試作のバックアップ上限（1MB・お務め1000件・雛形100件）を超えています。");
        return bytes;
    }

    public ImportPlan csv(byte[] bytes){
        var tasks=CsvImport.parse(bytes).stream().map(t->{t.setProgressStatus(settings.load().settings().initialProgress());return Task.from(t);}).toList();
        var data=new Backup(1,tasks,List.of(),null,null,null);
        return new ImportPlan(AccountScope.id(),data,null,true,null,duplicates(data),false);
    }

    public ImportPlan restore(byte[] bytes){
        if(bytes.length==0||bytes.length>1048576)throw new IllegalArgumentException("バックアップは1MB以下にしてください。");
        Backup data;
        try{data=json.readValue(bytes,Backup.class);}catch(RuntimeException ex){throw new IllegalArgumentException("対応するJSONバックアップを選んでください。");}
        if(data==null||!List.of(1,2,3).contains(data.version())||data.tasks()==null||data.templates()==null||data.tasks().size()>1000||data.templates().size()>100||data.version()>=2&&data.rules()==null)throw new IllegalArgumentException("バックアップの版・件数が範囲外です。");
        for(Task task:data.tasks()) {
            if(task==null||task.daily()==null||!validator.validate(task.todo()).isEmpty()||!Set.of("NOT_STARTED","NOT_COMPLETED","IN_PROGRESS","COMPLETED").contains(task.progressStatus()==null?"":task.progressStatus()))throw new IllegalArgumentException("お務めの入力値が不正です。");
            if(task.completedAt()!=null&&!task.progressStatus().equals("COMPLETED"))throw new IllegalArgumentException("完了日時と状態が一致しません。");
            for(LocalDate date:Arrays.asList(task.scheduledDate(),task.dueDate()))if(date!=null&&(date.getYear()<1||date.getYear()>9999))throw new IllegalArgumentException("日付が範囲外です。");
            for(LocalDateTime time:Arrays.asList(task.completedAt(),task.createdAt(),task.deletedAt()))if(time!=null&&(time.getYear()<1||time.getYear()>9999))throw new IllegalArgumentException("日時が範囲外です。");
        }
        int itemCount=0;
        for(Template template:data.templates()){
            if(template==null||template.name()==null||template.name().isBlank()||template.name().length()>100||template.items()==null||template.items().isEmpty())throw new IllegalArgumentException("雛形が不正です。");
            itemCount+=template.items().size();
            for(var item:template.items())if(item==null||item.getTaskName()==null||item.getTaskName().isBlank()||item.getTaskName().length()>255)throw new IllegalArgumentException("雛形のお務め名が不正です。");
        }
        if(itemCount>1000)throw new IllegalArgumentException("雛形のお務めは合計1000件以内にしてください。");
        if(data.settings()!=null && (!settings.valid(data.settings(),AppSettings.DEFAULTS)||data.settings().workdayMask()<0||data.settings().workdayMask()>127))throw new IllegalArgumentException("表示・勤務設定が不正です。");
        if(data.preferences()!=null)SharedPreferences.parse(SharedPreferences.json(data.preferences()));
        if(data.rules()!=null){
            if(data.rules().size()>100||data.version()==1&&!data.rules().isEmpty())throw new IllegalArgumentException("繰り返し設定の版・件数が不正です。");
            for(RepeatData rule:data.rules()){
                if(rule==null)throw new IllegalArgumentException("繰り返し設定が不正です。");RepeatService.validate(rule.rule());
                if(rule.generatedDates()==null||rule.generatedDates().size()>10000||new HashSet<>(rule.generatedDates()).size()!=rule.generatedDates().size()||rule.generatedDates().stream().anyMatch(d->d==null||d.getYear()<1||d.getYear()>9999))throw new IllegalArgumentException("繰り返しの作成済み日付が不正です。");
            }
        }
        String hash=hash(data);
        boolean restored=jdbc.queryForObject("SELECT COUNT(*) FROM account_restore_receipt WHERE owner_id=? AND file_hash=?",Integer.class,AccountScope.id(),hash)>0;
        return new ImportPlan(AccountScope.id(),data,settings.sharedView(settings.load()).revision(),false,hash,duplicates(data),restored);
    }

    private String hash(Backup data){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(data)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
    private List<String> duplicates(Backup data){
        var names=new HashSet<String>();todos.search("","asc").forEach(t->names.add(t.getTaskName()));todos.findTrash().forEach(t->names.add(t.getTaskName()));
        var matches=new ArrayList<String>();for(Task t:data.tasks())if(!names.add(t.taskName()))matches.add("お務め："+t.taskName());
        var templateNames=new HashSet<String>();templates.findAll().forEach(t->templateNames.add(t.getTemplateName()));for(Template t:data.templates())if(!templateNames.add(t.name()))matches.add("雛形："+t.name());
        var ruleNames=new HashSet<String>();repeats.rules().forEach(t->ruleNames.add(t.name()));if(data.rules()!=null)for(RepeatData r:data.rules())if(!ruleNames.add(r.name()))matches.add("繰り返し："+r.name());
        return List.copyOf(matches);
    }

    @Transactional
    public Result apply(ImportPlan plan,boolean restoreSettings) {return apply(plan,restoreSettings,false);}

    @Transactional
    public Result apply(ImportPlan plan,boolean restoreSettings,boolean allowDuplicates) {
        if(plan.owner()!=AccountScope.id())throw new IllegalArgumentException("確認時の利用者と異なります。");
        jdbc.queryForObject("SELECT user_id FROM app_users WHERE user_id=? FOR UPDATE",Long.class,AccountScope.id());
        if(!allowDuplicates&&!duplicates(plan.data()).isEmpty())throw new IllegalArgumentException("同名の候補があります。重複候補を確認して明示的に追加を選んでください。");
        if(!plan.csv()){
            if(jdbc.queryForObject("SELECT COUNT(*) FROM account_restore_receipt WHERE owner_id=? AND file_hash=?",Integer.class,AccountScope.id(),plan.fileHash())>0)throw new IllegalArgumentException("このバックアップは復元済みです。二重復元を中止しました。");
            jdbc.update("INSERT INTO account_restore_receipt(owner_id,file_hash,restored_at) VALUES (?,?,CURRENT_TIMESTAMP)",AccountScope.id(),plan.fileHash());
        }
        if(plan.data().rules()!=null&&repeats.rules().size()+plan.data().rules().size()>100)throw new IllegalArgumentException("追加後の繰り返し設定は100件以内にしてください。");
        // Always add new records. Original IDs and owners are not part of the backup format.
        for(Task item:plan.data().tasks()) {
            Todo task=item.todo();
            if(plan.csv())task.setProgressStatus(settings.load().settings().initialProgress());
            todos.create(task);
            if(!plan.csv())mapper.restoreMetadata(task.getTodoId(),AccountScope.id(),item.completedAt(),item.pinned(),item.createdAt(),item.deletedAt());
        }
        for(Template item:plan.data().templates())templates.save(new TodoTemplate(null,item.name(),item.items()));
        if(plan.data().rules()!=null)for(RepeatData rule:plan.data().rules()){
            long id=repeats.create(rule.rule());
            for(LocalDate date:rule.generatedDates())jdbc.update("INSERT INTO todo_repeat_occurrence(rule_id,occurrence_date,todo_id) VALUES (?,?,NULL)",id,date);
        }
        if(restoreSettings&&!plan.csv()&&plan.data().settings()!=null) {
            var loaded=settings.load();
            if(!settings.saveShared(plan.data().settings(),plan.data().buttonStyle()==null?loaded.buttonStyle():plan.data().buttonStyle(),loaded,plan.settingsRevision(),plan.data().preferences(),false))throw new IllegalArgumentException("設定が別端末で変わりました。復元全体を中止しました。");
            settings.mergeDayOverrides(plan.data().settings().dayOverrides());
        }
        return new Result(plan.data().tasks().size(),plan.data().templates().size(),plan.data().rules()==null?0:plan.data().rules().size(),restoreSettings&&plan.data().settings()!=null);
    }
}
