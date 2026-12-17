package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.tukumo_tyou.api.HolidayClient;

@Service
public class RepeatService {
    public record Rule(long id,String name,String memo,String mode,int mask,int day,LocalDate start,LocalDate end,boolean active,boolean respectWork,String missingDay,long version) {
        public boolean selectedDay(int weekday){return(mask&(1<<weekday))!=0;}
        public String dayLabel(int weekday){return List.of("日","月","火","水","木","金","土").get(weekday);}
        public Rule(long id,String name,String memo,String mode,int mask,int day,LocalDate start,LocalDate end,boolean active){this(id,name,memo,mode,mask,day,start,end,active,true,"SKIP",0);}
    }
    public record Plan(long owner,Rule rule,List<LocalDate> dates,String settingsRevision) {}
    private final JdbcTemplate jdbc;private final TodoService todos;private final AppSettingsService settings;private final HolidayClient holidays;
    public RepeatService(JdbcTemplate jdbc,TodoService todos,AppSettingsService settings,HolidayClient holidays){this.jdbc=jdbc;this.todos=todos;this.settings=settings;this.holidays=holidays;}
    public List<Rule> rules(){return jdbc.query("SELECT * FROM todo_repeat_rule WHERE owner_id=? ORDER BY rule_id DESC LIMIT 100",(r,n)->new Rule(r.getLong("rule_id"),r.getString("task_name"),r.getString("detail_memo"),r.getString("rule_mode"),r.getInt("weekday_mask"),r.getInt("month_day"),r.getDate("start_date").toLocalDate(),r.getDate("end_date")==null?null:r.getDate("end_date").toLocalDate(),r.getBoolean("active"),r.getBoolean("respect_work"),r.getString("missing_day"),r.getLong("rule_version")),AccountScope.id());}
    @Transactional public void create(String name,String memo,String mode,int mask,int day,LocalDate start,LocalDate end){
        create(new Rule(0,name,memo,mode,mask,day,start,end,true));
    }
    public static void validate(Rule rule){
        if(rule==null||rule.name()==null||rule.name().isBlank()||rule.name().length()>255||rule.memo()!=null&&rule.memo().length()>2000||!Set.of("WEEK","MONTH").contains(rule.mode()==null?"":rule.mode())||rule.start()==null||rule.start().getYear()<1||rule.start().getYear()>9999||rule.end()!=null&&(rule.end().isBefore(rule.start())||rule.end().getYear()>9999)||rule.mask()<0||rule.mask()>127||rule.mode().equals("WEEK")&&rule.mask()==0||rule.mode().equals("MONTH")&&(rule.day()<1||rule.day()>31)||!Set.of("SKIP","END").contains(rule.missingDay()==null?"":rule.missingDay()))throw new IllegalArgumentException("名前・開始終了日・曜日・月末の扱いを確認してください。");
    }
    @Transactional public long create(Rule rule){
        validate(rule);
        jdbc.queryForObject("SELECT user_id FROM app_users WHERE user_id=? FOR UPDATE",Long.class,AccountScope.id());
        if(jdbc.queryForObject("SELECT COUNT(*) FROM todo_repeat_rule WHERE owner_id=?",Integer.class,AccountScope.id())>=100)throw new IllegalArgumentException("繰り返し設定は100件まで登録できます。");
        jdbc.update("INSERT INTO todo_repeat_rule(owner_id,task_name,detail_memo,rule_mode,weekday_mask,month_day,start_date,end_date,respect_work,missing_day,active) VALUES (?,?,?,?,?,?,?,?,?,?,?)",AccountScope.id(),rule.name(),rule.memo(),rule.mode(),rule.mask(),rule.day(),rule.start(),rule.end(),rule.respectWork(),rule.missingDay(),rule.active());
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    }
    @Transactional public void edit(Rule rule){
        validate(rule);
        if(jdbc.update("UPDATE todo_repeat_rule SET task_name=?,detail_memo=?,rule_mode=?,weekday_mask=?,month_day=?,start_date=?,end_date=?,respect_work=?,missing_day=?,rule_version=rule_version+1 WHERE owner_id=? AND rule_id=? AND rule_version=? AND active=TRUE",rule.name(),rule.memo(),rule.mode(),rule.mask(),rule.day(),rule.start(),rule.end(),rule.respectWork(),rule.missingDay(),AccountScope.id(),rule.id(),rule.version())!=1)throw new IllegalArgumentException("設定が更新・停止されました。開き直してください。");
    }
    public static List<LocalDate> dates(Rule rule,LocalDate from,LocalDate to,AppSettings settings,Set<String> holidays){
        var result=new ArrayList<LocalDate>();
        for(LocalDate d=from;!d.isAfter(to);d=d.plusDays(1)){
            if(d.isBefore(rule.start())||rule.end()!=null&&d.isAfter(rule.end())||rule.respectWork()&&!settings.worksOn(d,holidays.contains(d.toString())))continue;
            int targetDay=rule.missingDay().equals("END")?Math.min(rule.day(),d.lengthOfMonth()):rule.day();
            if(rule.mode().equals("MONTH")?d.getDayOfMonth()==targetDay:(rule.mask()&(1<<(d.getDayOfWeek().getValue()%7)))!=0)result.add(d);
        }
        return List.copyOf(result);
    }
    public Plan preview(long id){
        return preview(id,LocalDate.now(ZoneId.of("Asia/Tokyo")));
    }
    public Plan preview(long id,LocalDate from){
        Rule rule=rules().stream().filter(r->r.id()==id&&r.active()).findFirst().orElseThrow(()->new IllegalArgumentException("繰り返し設定がありません。"));
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Tokyo"));
        if(from==null||from.isBefore(today)||from.isAfter(today.plusYears(2)))throw new IllegalArgumentException("作成開始日は今日から2年先まで指定できます。");
        var loaded=settings.load();LocalDate to=from.plusDays(29);
        Set<String> holidayDates=Set.of();
        if(rule.respectWork()&&loaded.settings().holidaysOff())try{holidayDates=holidays.getHolidays(from,to).keySet();}catch(RuntimeException ex){throw new IllegalArgumentException("祝日を確認できないため作成を保留します。");}
        var dates=dates(rule,from,to,loaded.settings(),holidayDates).stream().filter(d->jdbc.queryForObject("SELECT COUNT(*) FROM todo_repeat_occurrence WHERE rule_id=? AND occurrence_date=?",Integer.class,id,d)==0).toList();
        return new Plan(AccountScope.id(),rule,dates,settings.sharedView(loaded).revision());
    }
    @Transactional public void apply(Plan plan){
        if(plan.owner()!=AccountScope.id())throw new IllegalArgumentException("利用者が異なります。");
        jdbc.queryForObject("SELECT user_id FROM app_users WHERE user_id=? FOR UPDATE",Long.class,AccountScope.id());
        jdbc.queryForObject("SELECT settings_revision FROM app_settings WHERE owner_id=? FOR UPDATE",Long.class,AccountScope.id());
        var loaded=settings.load();if(!settings.sharedView(loaded).revision().equals(plan.settingsRevision()))throw new IllegalArgumentException("設定が更新されました。再確認してください。");
        var active=jdbc.queryForList("SELECT active,rule_version FROM todo_repeat_rule WHERE owner_id=? AND rule_id=? FOR UPDATE",AccountScope.id(),plan.rule().id());
        if(active.isEmpty()||!Boolean.TRUE.equals(active.getFirst().get("active"))||((Number)active.getFirst().get("rule_version")).longValue()!=plan.rule().version())throw new IllegalArgumentException("繰り返し設定は変更・停止されています。再確認してください。");
        for(LocalDate date:plan.dates()){
            if(jdbc.queryForObject("SELECT COUNT(*) FROM todo_repeat_occurrence WHERE rule_id=? AND occurrence_date=?",Integer.class,plan.rule().id(),date)>0)continue;
            Todo task=new Todo();task.setTaskName(plan.rule().name());task.setDetailMemo(plan.rule().memo());task.setDueDate(date);task.setScheduledDate(date);task.setDaily(false);task.setProgressStatus(loaded.settings().initialProgress());todos.create(task);
            jdbc.update("INSERT INTO todo_repeat_occurrence(rule_id,occurrence_date,todo_id) VALUES (?,?,?)",plan.rule().id(),date,task.getTodoId());
        }
    }
    public void stop(long id){jdbc.update("UPDATE todo_repeat_rule SET active=FALSE,rule_version=rule_version+1 WHERE owner_id=? AND rule_id=?",AccountScope.id(),id);}
}
