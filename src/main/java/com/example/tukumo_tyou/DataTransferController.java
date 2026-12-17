package com.example.tukumo_tyou;

import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Profile("!portfolio")
public class DataTransferController {
    private final DataTransferService service;
    public DataTransferController(DataTransferService service){this.service=service;}
    private record Pending(String token,long created,DataTransferService.ImportPlan plan) {}

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody ResponseEntity<String> invalid(IllegalArgumentException ex){return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).contentType(MediaType.TEXT_PLAIN).body(ex.getMessage());}

    @GetMapping("/api/account-backup.json")
    @ResponseBody ResponseEntity<byte[]> backup(){return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=tsukumo-backup-v5.json").contentType(MediaType.APPLICATION_JSON).body(service.exportBackup());}

    @PostMapping("/todos/import/preview")
    String preview(@RequestParam MultipartFile file,@RequestParam String format,HttpSession session,Model model,RedirectAttributes redirect){
        try{
            if(file.getSize()>1048576)throw new IllegalArgumentException("ファイルは1MB以下にしてください。");
            String name=file.getOriginalFilename();
            if(name==null||!(name.toLowerCase(java.util.Locale.ROOT).endsWith(format.equals("csv")?".csv":".json")))throw new IllegalArgumentException("ファイル形式が一致しません。");
            if(!format.equals("csv")&&!format.equals("json"))throw new IllegalArgumentException("対応しない形式です。");
            var plan=format.equals("csv")?service.csv(file.getBytes()):service.restore(file.getBytes());
            var pending=new Pending(UUID.randomUUID().toString(),System.currentTimeMillis(),plan);
            synchronized(session){session.setAttribute("importPlan",pending);}
            model.addAttribute("plan",plan);model.addAttribute("token",pending.token());return "import-confirm";
        }catch(java.io.IOException|IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());return "redirect:/todos";}
    }

    @PostMapping("/todos/import/apply")
    String apply(@RequestParam String token,@RequestParam(defaultValue="false") boolean restoreSettings,@RequestParam(defaultValue="false") boolean allowDuplicates,HttpSession session,RedirectAttributes redirect){
        Pending pending;
        synchronized(session){pending=(Pending)session.getAttribute("importPlan");if(pending==null||!pending.token().equals(token)||System.currentTimeMillis()-pending.created()>600000){redirect.addFlashAttribute("message","確認内容は期限切れか実行済みです。");return "redirect:/todos";}session.removeAttribute("importPlan");}
        try{var result=service.apply(pending.plan(),restoreSettings,allowDuplicates);redirect.addFlashAttribute("message","お務め"+result.tasks()+"件、雛形"+result.templates()+"件、繰り返し"+result.rules()+"件を追加しました。設定復元："+(result.settings()?"あり":"なし")+"。既存のお務めは保持しています。");}
        catch(IllegalArgumentException ex){redirect.addFlashAttribute("message",ex.getMessage());}
        return "redirect:/todos";
    }
}
