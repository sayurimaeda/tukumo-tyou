package com.example.tukumo_tyou;

import java.time.*;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.http.*;

@Controller @ControllerAdvice @Profile("!portfolio")
public class ConstructionController {
    public record SiteSummary(String id,String name,long total,long completed,long overdue){}
    private final ConstructionWorkspace work;private final AppSettingsService settings;private final TodoService todos;private final WeatherService weather;
    public ConstructionController(ConstructionWorkspace work,AppSettingsService settings,TodoService todos,WeatherService weather){this.work=work;this.settings=settings;this.todos=todos;this.weather=weather;}
    @ModelAttribute public void workspace(HttpServletRequest request,Model model){
        if(!request.getMethod().equals("GET")||!Set.of("/settings","/todos","/calendar","/progress","/templates").contains(request.getRequestURI()))return;
        try{
            var snapshot=work.load();
            model.addAttribute("cw",snapshot);
            model.addAttribute("siteNames",snapshot.data().sites().stream().collect(java.util.stream.Collectors.toMap(ConstructionWorkspace.Site::id,ConstructionWorkspace.Site::name)));
            if (Set.of("/todos","/templates").contains(request.getRequestURI())) return;
            String selectedDay=request.getParameter("workDate");if(selectedDay==null&&request.getRequestURI().equals("/calendar"))selectedDay=request.getParameter("date");LocalDate day=selectedDay==null?LocalDate.now(ZoneId.of("Asia/Tokyo")):LocalDate.parse(selectedDay);
            String site=request.getParameter("workSite");var config=settings.load().settings();
            String status=request.getParameter("status");if(status==null)status=request.getRequestURI().equals("/todos")?"INCOMPLETE":"ALL";
            final String filter=config.progressFilter(status);String keyword=request.getParameter("keyword");
            var tasks=work.tasks(snapshot.data(),site).stream().filter(t->config.matchesFilter(t,filter,LocalDate.now(ZoneId.of("Asia/Tokyo"))))
                .filter(t->keyword==null||t.getTaskName().contains(keyword))
                .sorted(Comparator.comparing(Todo::getStartsAt,Comparator.nullsLast(Comparator.naturalOrder()))).toList();
            model.addAttribute("cw",snapshot);model.addAttribute("workDate",day);model.addAttribute("workSite",site);model.addAttribute("workTasks",tasks);
            model.addAttribute("workAllTasks",work.tasks(snapshot.data(),null).stream()
                .filter(t->config.matchesFilter(t,"ALL",LocalDate.now(ZoneId.of("Asia/Tokyo"))))
                .sorted(Comparator.comparing(Todo::getStartsAt,Comparator.nullsLast(Comparator.naturalOrder()))).toList());
            var allTasks=work.tasks(snapshot.data(),null);var summaries=new ArrayList<SiteSummary>();
            for(var siteEntry:snapshot.data().sites()){var selected=allTasks.stream().filter(t->siteEntry.id().equals(snapshot.data().assignments().get(t.getTodoId().toString()))).toList();summaries.add(summary(siteEntry.id(),siteEntry.name(),selected,day));}
            var unassigned=allTasks.stream().filter(t->!snapshot.data().assignments().containsKey(t.getTodoId().toString())).toList();summaries.add(summary("NONE","現場未設定",unassigned,day));
            model.addAttribute("workSiteSummaries",summaries);
            model.addAttribute("workToday",tasks.stream().filter(t->t.occursOn(day)||day.equals(t.getDueDate())||day.equals(t.getScheduledDate())).toList());
            model.addAttribute("workTomorrow",tasks.stream().filter(t->t.occursOn(day.plusDays(1))||day.plusDays(1).equals(t.getDueDate())||day.plusDays(1).equals(t.getScheduledDate())).toList());
            model.addAttribute("workCompleted",tasks.stream().filter(t->"COMPLETED".equals(t.getProgressStatus())).count());
            model.addAttribute("workOverdue",tasks.stream().filter(t->!Boolean.TRUE.equals(t.getDaily())&&t.getDueDate()!=null&&t.getDueDate().isBefore(day)&&!"COMPLETED".equals(t.getProgressStatus())).count());
            model.addAttribute("workHours",ConstructionWorkspace.hours(snapshot.data(),day));
            if(request.getRequestURI().equals("/calendar")){
                var calendarHours=new TreeMap<String,ConstructionWorkspace.Hours>();
                for(int offset=0;offset<7;offset++){var d=day.plusDays(offset);var h=ConstructionWorkspace.hours(snapshot.data(),d);if(h!=null)calendarHours.put(d.toString(),h);}
                model.addAttribute("calendarHours",calendarHours);
            }
            model.addAttribute("workNote",snapshot.data().notes().getOrDefault(day.toString(),new ConstructionWorkspace.Note("","")));
            model.addAttribute("workLabel",work);
            if(request.getParameter("minutes")!=null)try{model.addAttribute("workFree",work.free(day,Integer.parseInt(request.getParameter("minutes"))));}catch(IllegalArgumentException ex){model.addAttribute("workWarning",ex.getMessage());}
        }catch(RuntimeException ex){model.addAttribute("workWarning","現場情報を取得できません。保存済み情報を確認してから再度お試しください。");}
    }
    @PostMapping("/construction/change") public String change(@RequestParam Map<String,String> p,RedirectAttributes redirect){
        try{ConstructionWorkspace.Hours h=null;if("hours".equals(p.get("action"))&&!p.containsKey("clear"))h=new ConstructionWorkspace.Hours(time(p,"start"),time(p,"end"),time(p,"breakStart"),time(p,"breakEnd"));
            work.change(Long.parseLong(p.get("revision")),p.get("action"),p.get("id"),p.get("name"),p.get("region"),p.get("memo"),"true".equals(p.get("archived")),p.get("task"),p.get("key"),h,new ConstructionWorkspace.Note(p.getOrDefault("handover",""),p.getOrDefault("addition","")));
            redirect.addFlashAttribute("constructionMessage","現場・勤務・日報の設定を保存しました。");
        }catch(IllegalArgumentException ex){redirect.addFlashAttribute("constructionMessage","保存できませんでした。入力内容・版を確認して開き直してください。");}
        if ("note".equals(p.get("action")) && "progress".equals(p.get("source"))) {
            redirect.addAttribute("workDate",p.get("key"));
            redirect.addAttribute("workSite",p.get("workSite"));
            if (p.containsKey("review")) redirect.addAttribute("review", "month".equals(p.get("review")) ? "month" : "week");
            if (p.containsKey("anchor")) redirect.addAttribute("anchor", p.get("anchor"));
            if (p.containsKey("status")) redirect.addAttribute("status", p.get("status"));
            return "redirect:/progress#report";
        }
        String section = switch (p.getOrDefault("action", "")) {
            case "site" -> "site-settings";
            case "assign" -> "site-assignment";
            case "hours" -> "work-hours";
            default -> "construction-settings";
        };
        redirect.addFlashAttribute("constructionSection", section);
        return "redirect:/settings#" + section;
    }
    private static LocalTime time(Map<String,String> p,String key){String s=p.get(key);return s==null||s.isBlank()?null:LocalTime.parse(s);}
    private static SiteSummary summary(String id,String name,List<Todo> tasks,LocalDate day){return new SiteSummary(id,name,tasks.size(),tasks.stream().filter(t->"COMPLETED".equals(t.getProgressStatus())).count(),tasks.stream().filter(t->!Boolean.TRUE.equals(t.getDaily())&&t.getDueDate()!=null&&t.getDueDate().isBefore(day)&&!"COMPLETED".equals(t.getProgressStatus())).count());}
    @GetMapping("/api/construction-reference.json") @ResponseBody public ResponseEntity<byte[]> export(){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON).body(work.export());}
    public record SiteForecast(String site,String region,OpenMeteo.Forecast forecast){}
    @GetMapping("/api/construction/weather") @ResponseBody public ResponseEntity<SiteForecast> siteForecast(@RequestParam String id){
        var site=work.load().data().sites().stream().filter(s->s.id().equals(id)&&!s.archived()).findFirst().orElse(null);
        if(site==null||site.region()==null||site.region().isBlank())return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();
        try{var places=weather.resolveRegion(site.region());var place=places.size()==1 ? places.getFirst() : null;
            if(place==null)return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore()).build();
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SiteForecast(site.name(),place.name(),weather.forecast(place)));
        }catch(RuntimeException ex){return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore()).build();}
    }
}
