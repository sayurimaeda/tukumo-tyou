package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Profile("!portfolio")
public class RepeatController {
    private final RepeatService service;
    public RepeatController(RepeatService service){this.service=service;}
    record Pending(String token,long created,RepeatService.Plan plan) {}
    @PostMapping("/todos/repeat/create")
    String create(@RequestParam String name,@RequestParam(defaultValue="") String memo,@RequestParam String mode,
            @RequestParam(required=false) Integer[] weekdays,@RequestParam(defaultValue="1") int day,
            @RequestParam LocalDate start,@RequestParam(required=false) LocalDate end,@RequestParam(defaultValue="true") boolean respectWork,@RequestParam(defaultValue="SKIP") String missingDay,RedirectAttributes redirect){
        try {service.create(new RepeatService.Rule(0,name,memo,mode,mask(weekdays),day,start,end,true,respectWork,missingDay,0));redirect.addFlashAttribute("message","繰り返し設定を保存しました。お務め作成は日付を確認して実行してください。");}
        catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());}return "redirect:/todos";
    }
    @PostMapping("/todos/repeat/{id}/preview")
    String preview(@PathVariable long id,@RequestParam(required=false) LocalDate from,HttpSession session,Model model,RedirectAttributes redirect){
        try {var plan=from==null?service.preview(id):service.preview(id,from);var pending=new Pending(UUID.randomUUID().toString(),System.currentTimeMillis(),plan);synchronized(session){session.setAttribute("repeatPlan",pending);}model.addAttribute("plan",plan);model.addAttribute("token",pending.token());return "repeat-confirm";}
        catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());return "redirect:/todos";}
    }
    @PostMapping("/todos/repeat/apply")
    String apply(@RequestParam String token,HttpSession session,RedirectAttributes redirect){
        Pending pending;synchronized(session){pending=(Pending)session.getAttribute("repeatPlan");if(pending==null||!pending.token().equals(token)||System.currentTimeMillis()-pending.created()>600000){redirect.addFlashAttribute("message","確認は期限切れか実行済みです。");return "redirect:/todos";}session.removeAttribute("repeatPlan");}
        try{service.apply(pending.plan());redirect.addFlashAttribute("message","確認した日付のお務めを作成しました。作成済みの日付は重複追加しません。");}catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());}return "redirect:/todos";
    }
    @PostMapping("/todos/repeat/{id}/stop")
    String stop(@PathVariable long id,RedirectAttributes redirect){service.stop(id);redirect.addFlashAttribute("message","以降の作成を停止しました。作成済みのお務めは保持されます。");return "redirect:/todos";}
    @PostMapping("/todos/repeat/{id}/edit")
    String edit(@PathVariable long id,@RequestParam long version,@RequestParam String name,@RequestParam(defaultValue="") String memo,
            @RequestParam String mode,@RequestParam(required=false) Integer[] weekdays,@RequestParam(defaultValue="1") int day,
            @RequestParam LocalDate start,@RequestParam(required=false) LocalDate end,@RequestParam(defaultValue="true") boolean respectWork,
            @RequestParam(defaultValue="SKIP") String missingDay,RedirectAttributes redirect){
        try {service.edit(new RepeatService.Rule(id,name,memo,mode,mask(weekdays),day,start,end,true,respectWork,missingDay,version));redirect.addFlashAttribute("message","今後の未作成分の設定を変更しました。作成済みのお務めは変更しません。");}
        catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());}return "redirect:/todos";
    }
    private static int mask(Integer[] weekdays){int mask=0;if(weekdays!=null)for(int w:weekdays){if(w<0||w>6)throw new IllegalArgumentException("曜日が不正です。");mask|=1<<w;}return mask;}
}
