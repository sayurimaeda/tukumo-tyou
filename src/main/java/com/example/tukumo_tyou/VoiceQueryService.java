package com.example.tukumo_tyou;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import com.example.tukumo_tyou.api.HolidayClient;

@Service
public class VoiceQueryService {
    public record Reply(String message,Map<String,Object> facts,BulkTodoService.Plan plan) {}
    private final TodoService todos;private final AppSettingsService settings;private final BulkTodoService bulk;private final HolidayClient holidays;
    private final ConstructionWorkspace workspace;private final WeatherService weather;
    @org.springframework.beans.factory.annotation.Autowired
    public VoiceQueryService(TodoService todos,AppSettingsService settings,BulkTodoService bulk,HolidayClient holidays,
                             ConstructionWorkspace workspace,WeatherService weather){this.todos=todos;this.settings=settings;this.bulk=bulk;this.holidays=holidays;this.workspace=workspace;this.weather=weather;}
    VoiceQueryService(TodoService todos,AppSettingsService settings,BulkTodoService bulk,HolidayClient holidays){this(todos,settings,bulk,holidays,null,null);}
    private static final Pattern CHANGE=Pattern.compile("^(.+?)を(完了|進行中|未着手|未完了)(?:にする|に戻す|にして|に戻して)?[。！!]?$");
    public Reply preview(String transcript){
        String text=transcript.strip();var loaded=settings.load();if(!loaded.available())throw new IllegalArgumentException("勤務設定を読み込めないため、予定の案内を保留します。");var configuration=loaded.settings();LocalDate today=LocalDate.now(ZoneId.of("Asia/Tokyo"));
        var change=CHANGE.matcher(text);
        if(change.matches()){
            String rawName=change.group(1).strip();String shortName=rawName.endsWith("のお務め")?rawName.substring(0,rawName.length()-4):rawName;
            var matches=todos.search("","asc").stream().filter(t->t.getTaskName().equals(rawName)||t.getTaskName().equals(shortName)).toList();
            if(matches.size()!=1)return new Reply(matches.isEmpty()?"一致するお務めがありません。":"同名のお務めが複数あるため選択できません。お務め帖から操作してください。",null,null);
            String action=progressAction(change.group(2), configuration);
            if (action == null) return new Reply("現在の進捗方式ではその状態を使えません。進捗は変更していません。",null,null);
            Todo target=matches.getFirst();String name=target.getTaskName();var plan=bulk.preview(List.of(target.getTodoId()+":"+target.editToken()),action,null,null,configuration);
            return new Reply("認識内容："+text+"。対象："+name+"。変更先："+plan.label()+"。確認ボタンを押すまで変更しません。",null,plan);
        }
        List<Todo> all=todos.search("","asc");List<Todo> result;String title;
        if(text.contains("コマンド"))return new Reply("音声操作：明日・今週・来週・指定日のお務め、期限超過・期限が近いお務め、登録済みのお務めのない勤務日、現場のお務め・予定・天気、空き時間候補を確認できます。進捗変更は対象と変更先を確認してから実行します。空き時間候補は登録予定から算出した目安で、実際の空きを保証しません。",null,null);
        var siteTasks=Pattern.compile("^(.+?)の現場のお務め(?:一覧)?$").matcher(text);
        if(siteTasks.matches())return siteTasks(siteTasks.group(1));
        var siteWeather=Pattern.compile("^(.+?)の現場の天気(?:予報)?$").matcher(text);
        if(siteWeather.matches())return siteWeather(siteWeather.group(1));
        var siteDate=Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})の(.+?)の現場の予定$").matcher(text);
        if(siteDate.matches()){
            LocalDate date;try{date=LocalDate.parse(siteDate.group(1));}catch(DateTimeException ex){throw new IllegalArgumentException("日付をYYYY-MM-DDで確認してください。");}
            return siteTasks(siteDate.group(2),date);
        }
        var freeTime=Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})の空き時間(?:候補)?$").matcher(text);
        if(freeTime.matches())return freeSlots(freeTime.group(1),configuration);
        if(text.startsWith("期限超過")){result=all.stream().filter(t->configuration.matchesFilter(t,"OVERDUE",today)).toList();title="期限超過のお務め";}
        else if(text.startsWith("期限が近い")){result=all.stream().filter(t->!Boolean.TRUE.equals(t.getDaily())&&!"COMPLETED".equals(t.getProgressStatus())&&t.getDueDate()!=null&&!t.getDueDate().isBefore(today)&&!t.getDueDate().isAfter(today.plusDays(3))).toList();title="今日から3日先までに期限があるお務め";}
        else if(text.contains("お務めのない勤務日")){
            LocalDate end=today.plusDays(6);Set<String> off=holidayDates(configuration,today,end);var empty=new ArrayList<Map<String,Object>>();
            for(LocalDate d=today;!d.isAfter(end);d=d.plusDays(1)){final LocalDate target=d;if(configuration.worksOn(d,off.contains(d.toString()))&&all.stream().noneMatch(t->Boolean.TRUE.equals(t.getDaily())||target.equals(t.getDueDate())||target.equals(t.getScheduledDate())||t.occursOn(target)))empty.add(Map.of("taskName",d.toString()));}
            String label="今日から7日間で、日付のあるお務めと毎日のお務めが登録されていない勤務日。実際の空き時間を示すものではありません";
            return new Reply(label+"："+empty.size()+"日です。",Map.of("queryTitle",label,"total",empty.size(),"tasks",empty,"unit","日"),null);
        }else{
            LocalDate from,to;
            if(text.startsWith("明日")){from=today.plusDays(1);to=from;}
            else if(text.startsWith("今週")||text.startsWith("来週")){from=today.minusDays(today.getDayOfWeek().getValue()%7);if(text.startsWith("来週"))from=from.plusDays(7);to=from.plusDays(6);}
            else{
                var iso=Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})の(?:お務め|予定).*$").matcher(text);
                var jp=Pattern.compile("^(\\d{4})年(\\d{1,2})月(\\d{1,2})日の(?:お務め|予定).*$").matcher(text);
                try{if(iso.matches())from=LocalDate.parse(iso.group(1));else if(jp.matches())from=LocalDate.of(Integer.parseInt(jp.group(1)),Integer.parseInt(jp.group(2)),Integer.parseInt(jp.group(3)));else return new Reply("この追加コマンドは認識できません。コマンド一覧を確認してください。",null,null);}catch(DateTimeException ex){throw new IllegalArgumentException("指定日を確認してください。YYYY-MM-DDで指定できます。");}if(from.getYear()<1)throw new IllegalArgumentException("指定年は1年以降にしてください。");to=from;
            }
            Set<String> off=holidayDates(configuration,from,to);boolean daily=false;for(LocalDate d=from;!d.isAfter(to);d=d.plusDays(1))if(configuration.worksOn(d,off.contains(d.toString())))daily=true;final boolean includeDaily=daily;
            final LocalDate first=from,last=to;
            result=todos.search("","asc",from,to).stream().filter(t->!Boolean.TRUE.equals(t.getDaily())||includeDaily
                ||t.getDueDate()!=null&&!t.getDueDate().isBefore(first)&&!t.getDueDate().isAfter(last)
                ||t.getScheduledDate()!=null&&!t.getScheduledDate().isBefore(first)&&!t.getScheduledDate().isAfter(last)
                ||t.getStartsAt()!=null&&t.getStartsAt().toLocalDate().compareTo(last)<=0&&t.getEndsAt().isAfter(first.atStartOfDay())).toList();title=from+"から"+to+"のお務め（現在の状態）";
        }
        var tasks=result.stream().limit(20).map(t->Map.<String,Object>of("taskName",t.getTaskName(),"startsAt",t.getStartsAt()==null?"":t.getStartsAt().toString(),"endsAt",t.getEndsAt()==null?"":t.getEndsAt().toString())).toList();
        return new Reply(title+"は"+result.size()+"件です。先頭20件まで案内します。",Map.of("queryTitle",title,"total",result.size(),"tasks",tasks),null);
    }
    static String progressAction(String requested, AppSettings settings) {
        String action=switch(requested){
            case "完了"->"COMPLETED";
            case "進行中"->"IN_PROGRESS";
            case "未完了"->"NOT_COMPLETED";
            case "未着手"->settings.isTwoStep()?"NOT_COMPLETED":"NOT_STARTED";
            default->null;
        };
        return action!=null&&settings.acceptsProgress(action)?action:null;
    }
    private Reply siteTasks(String name){return siteTasks(name,null);}
    private Reply siteTasks(String name,LocalDate date){
        if(workspace==null)return new Reply("現場の照会は利用できません。",null,null);
        var data=workspace.load().data();var matches=data.sites().stream().filter(s->!s.archived()&&s.name().equals(name)).toList();
        if(matches.isEmpty())return new Reply("その名前の現場は見つかりません。現場名をそのまま指定してください。",null,null);
        if(matches.size()!=1)return new Reply("同じ名前の現場が複数あるため特定できません。しつらえから対象を確認してください。",null,null);
        var site=matches.getFirst();var tasks=workspace.tasks(data,site.id()).stream()
                .filter(t->date==null||t.occursOn(date)||date.equals(t.getScheduledDate())||date.equals(t.getDueDate()))
                .toList();
        String title=(date==null?"":date+"の")+site.name()+"の現場のお務め（現在の状態）";
        var facts=tasks.stream().limit(20).map(t->Map.<String,Object>of("taskName",t.getTaskName(),"status",t.getProgressStatus(),"startsAt",t.getStartsAt()==null?"":t.getStartsAt().toString(),"endsAt",t.getEndsAt()==null?"":t.getEndsAt().toString())).toList();
        return new Reply(title+"は"+tasks.size()+"件です。先頭20件まで案内します。",Map.of("queryTitle",title,"total",tasks.size(),"tasks",facts),null);
    }
    private Reply siteWeather(String name){
        if(workspace==null||weather==null)return new Reply("現場の天気照会は利用できません。",null,null);
        var matches=workspace.load().data().sites().stream().filter(s->!s.archived()&&s.name().equals(name)).toList();
        if(matches.isEmpty())return new Reply("その名前の現場は見つかりません。現場名をそのまま指定してください。",null,null);
        if(matches.size()!=1)return new Reply("同じ名前の現場が複数あるため特定できません。しつらえから対象を確認してください。",null,null);
        var site=matches.getFirst();if(site.region()==null||site.region().isBlank())return new Reply("この現場の天気地域は未設定です。しつらえから地域を設定してください。",null,null);
        try{var places=weather.resolveRegion(site.region());
            if(places.size()!=1)return new Reply("設定地域の予報地点を一意に確認できません。現場の地域をしつらえから選び直してください。",null,null);
            var forecast=weather.forecast(places.getFirst());
            var spoken=forecast.days().stream().map(d->{var parts=new ArrayList<String>();parts.add(d.date().toString());if(d.weather()!=null)parts.add(d.weather());if(d.high()!=null)parts.add("最高"+d.high()+"度");if(d.low()!=null)parts.add("最低"+d.low()+"度");if(d.rain()!=null)parts.add("降水確率"+d.rain()+"パーセント");return Map.<String,Object>of("taskName",String.join("、",parts));}).toList();
            String title=site.name()+"の天気予報";
            return new Reply(title+"を取得しました。",Map.of("queryTitle",title,"total",spoken.size(),"tasks",spoken),null);
        }catch(RuntimeException ex){return new Reply("この現場の天気予報を取得できません。予定の照会は引き続き利用できます。",null,null);}
    }
    private Reply freeSlots(String rawDate,AppSettings configuration){
        if(workspace==null) return new Reply("空き時間候補を取得できません。",null,null);
        LocalDate date;try{date=LocalDate.parse(rawDate);}catch(DateTimeException ex){throw new IllegalArgumentException("日付をYYYY-MM-DDで確認してください。");}
        Set<String> off=holidayDates(configuration,date,date);boolean holiday=off.contains(date.toString());
        try{var slots=workspace.free(date,1,holiday);var facts=slots.stream().map(s->Map.<String,Object>of("start",s.start().toString(),"end",s.end().toString())).toList();
            String title=date+"の勤務時間・休憩・時刻付き予定から算出した空き時間候補";
            var spoken=slots.stream().map(s->Map.<String,Object>of("taskName",s.start().toLocalTime()+"から"+s.end().toLocalTime()+"まで")).toList();
            return new Reply(title+"は"+slots.size()+"件です。登録内容からの候補であり、実際に空いていることを保証しません。",Map.of("queryTitle",title,"total",slots.size(),"slots",facts,"tasks",spoken),null);
        }catch(RuntimeException ex){return new Reply("勤務時間または休日情報を確認できないため、空き時間候補を案内できません。",null,null);}
    }
    private Set<String> holidayDates(AppSettings configuration,LocalDate from,LocalDate to){if(!configuration.holidaysOff())return Set.of();boolean needs=false;for(LocalDate d=from;!d.isAfter(to);d=d.plusDays(1))if(!configuration.dayOverrides().containsKey(d.toString()))needs=true;if(!needs)return Set.of();try{return holidays.getHolidays(from,to).keySet();}catch(RuntimeException ex){throw new IllegalArgumentException("祝日情報を確認できないため、日付の案内を保留します。");}}
}
