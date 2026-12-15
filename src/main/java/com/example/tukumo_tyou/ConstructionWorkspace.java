package com.example.tukumo_tyou;

import java.time.*;
import java.math.BigInteger;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Isolated, owner-scoped construction trial. No changes to the existing task schema. */
@Service
public class ConstructionWorkspace {
    public record Site(String id,String name,String region,String memo,boolean archived){}
    public record Hours(LocalTime start,LocalTime end,LocalTime breakStart,LocalTime breakEnd){
        public void validate(){if(start==null||end==null||!start.isBefore(end)||((breakStart==null)!=(breakEnd==null))||breakStart!=null&&(!breakStart.isBefore(breakEnd)||breakStart.isBefore(start)||breakEnd.isAfter(end)))throw new IllegalArgumentException("勤務は同日内で開始より後に終了し、休憩は勤務内の開始・終了を指定してください。");}
    }
    public record Note(String handover,String addition){}
    public record Data(List<Site> sites,Map<String,String> assignments,Map<String,Hours> hours,Map<String,Note> notes){}
    public record Snapshot(long revision,Data data){}
    public record Slot(LocalDateTime start,LocalDateTime end){}
    private final JdbcTemplate jdbc;private final TodoService todos;private final AppSettingsService settings;
    private final JsonMapper json=JsonMapper.builder().build();
    public ConstructionWorkspace(JdbcTemplate jdbc,TodoService todos,AppSettingsService settings){this.jdbc=jdbc;this.todos=todos;this.settings=settings;}
    static Data empty(){return new Data(List.of(),Map.of(),Map.of(),Map.of());}
    public Snapshot load(){return jdbc.query("SELECT revision,document_json FROM construction_workspace WHERE owner_id=?",(r,n)->new Snapshot(r.getLong(1),json.readValue(r.getString(2),Data.class)),AccountScope.id()).stream().findFirst().orElse(new Snapshot(0,empty()));}
    /** Merge a v4 backup without replacing any existing owner data. Called inside the restore transaction. */
    @Transactional public void mergeBackup(Data imported,Map<String,String> taskIdMap){
        if(imported==null)return;
        jdbc.queryForObject("SELECT user_id FROM app_users WHERE user_id=? FOR UPDATE",Long.class,AccountScope.id());
        Snapshot current=load();var sites=new ArrayList<>(current.data().sites());var hours=new TreeMap<>(current.data().hours());var notes=new TreeMap<>(current.data().notes());var assignments=new TreeMap<>(current.data().assignments());
        var siteIds=new HashSet<String>();var siteMap=new HashMap<String,String>();
        for(Site site:imported.sites()){
            if(site==null||site.id()==null||site.id().isBlank()||!siteIds.add(site.id())||site.name()==null||site.name().isBlank()||site.name().length()>100||site.region()!=null&&site.region().length()>100||site.memo()!=null&&site.memo().length()>2000)throw new IllegalArgumentException("バックアップの現場情報が不正です。");
            String id=UUID.randomUUID().toString();siteMap.put(site.id(),id);sites.add(new Site(id,site.name(),site.region()==null?"":site.region(),site.memo()==null?"":site.memo(),site.archived()));
        }
        for(var entry:imported.hours().entrySet()){
            validKey(entry.getKey());Hours value=entry.getValue();if(value==null)throw new IllegalArgumentException("バックアップの勤務時間が不正です。");value.validate();
            Hours old=hours.putIfAbsent(entry.getKey(),value);if(old!=null&&!old.equals(value))throw new IllegalArgumentException("同じ日の勤務時間が既存データと異なります。復元を中止しました。");
        }
        for(var entry:imported.notes().entrySet()){
            LocalDate.parse(entry.getKey());Note value=entry.getValue();if(value==null)throw new IllegalArgumentException("バックアップの日報が不正です。");check(value.handover(),2000,false);check(value.addition(),2000,false);
            Note old=notes.putIfAbsent(entry.getKey(),value);if(old!=null&&!old.equals(value))throw new IllegalArgumentException("同じ日の日報が既存データと異なります。復元を中止しました。");
        }
        for(var entry:imported.assignments().entrySet()){
            String task=taskIdMap.get(entry.getKey()),site=siteMap.get(entry.getValue());
            if(task==null||site==null)throw new IllegalArgumentException("現場とお務めの関連付けを復元できません。バックアップ全体を取り消しました。");
            assignments.put(task,site);
        }
        if(sites.size()>100||assignments.size()>10000||hours.size()>3668||notes.size()>3660)throw new IllegalArgumentException("業務データの復元上限を超えています。");
        String document=json.writeValueAsString(new Data(sites,assignments,hours,notes));
        jdbc.update("INSERT INTO construction_workspace(owner_id,document_json,revision) VALUES (?,?,1) ON DUPLICATE KEY UPDATE document_json=VALUES(document_json),revision=revision+1",AccountScope.id(),document);
    }
    @Transactional public void change(long revision,String action,String id,String name,String region,String memo,boolean archived,String task,String key,Hours hours,Note note){
        jdbc.queryForObject("SELECT user_id FROM app_users WHERE user_id=? FOR UPDATE",Long.class,AccountScope.id());
        Snapshot snapshot=load();if(revision!=snapshot.revision())throw new IllegalArgumentException("別端末で更新されました。開き直してください。");
        var sites=new ArrayList<>(snapshot.data().sites());var assignments=new TreeMap<>(snapshot.data().assignments());var schedules=new TreeMap<>(snapshot.data().hours());var notes=new TreeMap<>(snapshot.data().notes());
        switch(action){
            case "site" -> {check(name,100,true);check(region,100,false);check(memo,2000,false);String siteId=id==null||id.isBlank()?UUID.randomUUID().toString():id;
                if(id!=null&&!id.isBlank()&&sites.stream().noneMatch(s->s.id().equals(id)))throw new IllegalArgumentException("現場が見つかりません。");
                sites.removeIf(s->s.id().equals(siteId));sites.add(new Site(siteId,name.strip(),region==null?"":region,memo==null?"":memo,archived));if(sites.size()>100)throw new IllegalArgumentException("試作上限は現場100件です。");}
            case "assign" -> {Todo todo=todos.findById(new BigInteger(task));if(todo==null)throw new IllegalArgumentException("お務めが見つかりません。");
                if(id==null||id.isBlank())assignments.remove(task);else{if(sites.stream().noneMatch(s->s.id().equals(id)&&!s.archived()))throw new IllegalArgumentException("利用中の本人の現場を選んでください。");assignments.put(task,id);}if(assignments.size()>10000)throw new IllegalArgumentException("割当上限10000件です。");}
            case "hours" -> {validKey(key);if(hours==null)schedules.remove(key);else{hours.validate();schedules.put(key,hours);}if(schedules.size()>3668)throw new IllegalArgumentException("時間設定の上限です。");}
            case "note" -> {LocalDate.parse(key);check(note.handover(),2000,false);check(note.addition(),2000,false);notes.put(key,note);if(notes.size()>3660)throw new IllegalArgumentException("日報追記上限3660日です。");}
            default -> throw new IllegalArgumentException("操作を確認してください。");
        }
        String document=json.writeValueAsString(new Data(sites,assignments,schedules,notes));
        jdbc.update("INSERT INTO construction_workspace(owner_id,document_json,revision) VALUES (?,?,1) ON DUPLICATE KEY UPDATE document_json=VALUES(document_json),revision=revision+1",AccountScope.id(),document);
    }
    private static void check(String s,int max,boolean required){if(required&&(s==null||s.isBlank())||s!=null&&(s.length()>max||s.chars().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t')))throw new IllegalArgumentException("入力の長さ・内容を確認してください。");}
    private static void validKey(String key){if("DEFAULT".equals(key)||key!=null&&key.matches("[1-7]"))return;LocalDate d=LocalDate.parse(key);if(d.getYear()<1||d.getYear()>9999)throw new IllegalArgumentException("日付範囲外です。");}
    public static Hours hours(Data data,LocalDate date){return data.hours().getOrDefault(date.toString(),data.hours().getOrDefault(Integer.toString(date.getDayOfWeek().getValue()),data.hours().get("DEFAULT")));}
    public List<Todo> tasks(Data data,String site){var all=todos.search("","asc");if(site==null||site.isBlank())return all;return all.stream().filter(t->"NONE".equals(site)?!data.assignments().containsKey(t.getTodoId().toString()):site.equals(data.assignments().get(t.getTodoId().toString()))).toList();}
    public String siteName(Data data,Todo t){String id=data.assignments().get(t.getTodoId().toString());return data.sites().stream().filter(s->s.id().equals(id)).map(Site::name).findFirst().orElse("現場なし");}
    public List<Slot> free(LocalDate date,int minutes){
        return free(date,minutes,null);
    }
    public List<Slot> free(LocalDate date,int minutes,Boolean holiday){
        if(minutes<1||minutes>1440)throw new IllegalArgumentException("必要時間は1〜1440分です。");
        var loaded=settings.load();if(!loaded.available())throw new IllegalArgumentException("勤務設定を取得できません。");
        var config=loaded.settings();
        if(config.holidaysOff()&&!config.dayOverrides().containsKey(date.toString())&&holiday==null)throw new IllegalArgumentException("祝日の扱いを確認できません。");
        if(!config.worksOn(date,Boolean.TRUE.equals(holiday)))return List.of();Hours h=hours(load().data(),date);if(h==null)throw new IllegalArgumentException("勤務時間が未設定です。空き時間を推測できません。");
        var busy=new ArrayList<Slot>();if(h.breakStart()!=null)busy.add(new Slot(date.atTime(h.breakStart()),date.atTime(h.breakEnd())));
        for(Todo t:todos.search("","asc",date,date))if(t.getStartsAt()!=null)busy.add(new Slot(t.getStartsAt(),t.getEndsAt()));
        return gaps(date.atTime(h.start()),date.atTime(h.end()),busy,minutes);
    }
    public static List<Slot> gaps(LocalDateTime start,LocalDateTime end,List<Slot> busy,int minutes){
        var result=new ArrayList<Slot>();LocalDateTime cursor=start;
        for(Slot slot:busy.stream().sorted(Comparator.comparing(Slot::start)).toList()){
            if(!slot.end().isAfter(cursor)||!slot.start().isBefore(end))continue;
            LocalDateTime next=slot.start().isBefore(end)?slot.start():end;if(Duration.between(cursor,next).toMinutes()>=minutes)result.add(new Slot(cursor,next));
            if(slot.end().isAfter(cursor))cursor=slot.end();if(!cursor.isBefore(end))break;
        }
        if(Duration.between(cursor,end).toMinutes()>=minutes)result.add(new Slot(cursor,end));return result;
    }
    public byte[] export(){return json.writeValueAsBytes(Map.of("version",1,"kind","construction-workspace-reference","data",load().data()));}
}
