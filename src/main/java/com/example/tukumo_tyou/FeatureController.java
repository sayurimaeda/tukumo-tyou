package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class FeatureController {
    private final BulkTodoService bulk;
    private final OperationJournal journal;
    public FeatureController(BulkTodoService bulk,OperationJournal journal){this.bulk=bulk;this.journal=journal;}
    private record Pending(String token,BulkTodoService.Plan plan,long created) {}

    @PostMapping("/todos/bulk/preview")
    String preview(@RequestParam(required=false) List<String> selected,@RequestParam String action,
            @RequestParam(required=false) LocalDate date,@RequestParam(required=false) Integer days,
            @ModelAttribute(value="appSettings",binding=false) AppSettings settings,HttpSession session,Model model,RedirectAttributes redirect) {
        try {
            var plan=bulk.preview(selected,action,date,days,settings);
            var pending=new Pending(UUID.randomUUID().toString(),plan,System.currentTimeMillis());
            synchronized(session){session.setAttribute("bulkPlan",pending);}
            model.addAttribute("plan",plan);model.addAttribute("token",pending.token());
            return "feature-confirm";
        } catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());return "redirect:/todos";}
    }

    @PostMapping("/todos/bulk/apply")
    String apply(@RequestParam String token,HttpSession session,
            @ModelAttribute(value="appSettings",binding=false) AppSettings settings,RedirectAttributes redirect) {
        Pending pending;
        synchronized(session){pending=(Pending)session.getAttribute("bulkPlan");
            if(pending==null||!pending.token().equals(token)||System.currentTimeMillis()-pending.created()>600000){redirect.addFlashAttribute("message","確認内容は期限切れか実行済みです。選び直してください。");return "redirect:/todos";}
            session.removeAttribute("bulkPlan");}
        try {bulk.apply(pending.plan(),settings);redirect.addFlashAttribute("message",pending.plan().changes().size()+"件を変更しました。");}
        catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());}
        return "redirect:/todos";
    }

    @PostMapping("/todos/history/{id}/undo")
    String undo(@PathVariable long id,RedirectAttributes redirect) {
        try {journal.undo(id);redirect.addFlashAttribute("message","変更を取り消しました。");}
        catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());}
        return "redirect:/todos";
    }
}
