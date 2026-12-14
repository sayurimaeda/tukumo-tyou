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
    private final ConstructionWorkspace work;private final AppSettingsService settings;private final TodoService todos;
    public ConstructionController(ConstructionWorkspace work,AppSettingsService settings,TodoService todos){this.work=work;this.settings=settings;this.todos=todos;}
    @ModelAttribute public void workspace(HttpServletRequest request,Model model){
        if(!request.getMethod().equals("GET")||!Set.of("/settings","/todos","/calendar","/progress").contains(request.getRequestURI()))return;
        try{
            var snapshot=work.load();LocalDate day=request.getParameter("workDate")==null?LocalDate.now(ZoneId.of("Asia/Tokyo")):LocalDate.parse(request.getParameter("workDate"));
            String site=request.getParameter("workSite");var config=settings.load().settings();
            String status=request.getParameter("status");if(status==null)status=request.getRequestURI().equals("/todos")?"INCOMPLETE":"ALL";
            final String filter=config.progressFilter(status);String keyword=request.getParameter("keyword");
            var tasks=work.tasks(snapshot.data(),site).stream().filter(t->config.matchesFilter(t,filter,LocalDate.now(ZoneId.of("Asia/Tokyo"))))
                .filter(t->keyword==null||t.getTaskName().contains(keyword))
                .sorted(Comparator.comparing(Todo::getStartsAt,Comparator.nullsLast(Comparator.naturalOrder()))).toList();
            if(request.getRequestURI().equals("/todos")){
                int page=request.getParameter("page")==null?1:Integer.parseInt(request.getParameter("page"));
                var ids=todos.searchPage(keyword,request.getParameter("order"),filter,LocalDate.now(ZoneId.of("Asia/Tokyo")),page).todos().stream().map(Todo::getTodoId).collect(java.util.stream.Collectors.toSet());
                tasks=tasks.stream().filter(t->ids.contains(t.getTodoId())).toList();
            }
            model.addAttribute("cw",snapshot);model.addAttribute("workDate",day);model.addAttribute("workSite",site);model.addAttribute("workTasks",tasks);
            model.addAttribute("workToday",tasks.stream().filter(t->t.occursOn(day)||day.equals(t.getDueDate())||day.equals(t.getScheduledDate())).toList());
            model.addAttribute("workTomorrow",tasks.stream().filter(t->t.occursOn(day.plusDays(1))||day.plusDays(1).equals(t.getDueDate())||day.plusDays(1).equals(t.getScheduledDate())).toList());
            model.addAttribute("workCompleted",tasks.stream().filter(t->"COMPLETED".equals(t.getProgressStatus())).count());
            model.addAttribute("workOverdue",tasks.stream().filter(t->!Boolean.TRUE.equals(t.getDaily())&&t.getDueDate()!=null&&t.getDueDate().isBefore(day)&&!"COMPLETED".equals(t.getProgressStatus())).count());
            model.addAttribute("workHours",ConstructionWorkspace.hours(snapshot.data(),day));
            model.addAttribute("workNote",snapshot.data().notes().getOrDefault(day.toString(),new ConstructionWorkspace.Note("","")));
            model.addAttribute("workLabel",work);
            if(request.getParameter("minutes")!=null)try{model.addAttribute("workFree",work.free(day,Integer.parseInt(request.getParameter("minutes"))));}catch(IllegalArgumentException ex){model.addAttribute("workWarning",ex.getMessage());}
        }catch(RuntimeException ex){model.addAttribute("workWarning","業務管理の試作データを取得できません。既存機能の確認を続けてください。");}
    }
    @PostMapping("/construction/change") public String change(@RequestParam Map<String,String> p,RedirectAttributes redirect){
        try{ConstructionWorkspace.Hours h=null;if("hours".equals(p.get("action"))&&!p.containsKey("clear"))h=new ConstructionWorkspace.Hours(time(p,"start"),time(p,"end"),time(p,"breakStart"),time(p,"breakEnd"));
            work.change(Long.parseLong(p.get("revision")),p.get("action"),p.get("id"),p.get("name"),p.get("region"),p.get("memo"),"true".equals(p.get("archived")),p.get("task"),p.get("key"),h,new ConstructionWorkspace.Note(p.getOrDefault("handover",""),p.getOrDefault("addition","")));
            redirect.addFlashAttribute("constructionMessage","業務管理の試作設定を保存しました。");
        }catch(IllegalArgumentException ex){redirect.addFlashAttribute("constructionMessage","保存できませんでした。入力内容・版を確認して開き直してください。");}
        return "redirect:/settings";
    }
    private static LocalTime time(Map<String,String> p,String key){String s=p.get(key);return s==null||s.isBlank()?null:LocalTime.parse(s);}
    @GetMapping("/api/construction-reference.json") @ResponseBody public ResponseEntity<byte[]> export(){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON).body(work.export());}
}
