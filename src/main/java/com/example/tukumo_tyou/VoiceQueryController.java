package com.example.tukumo_tyou;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!portfolio")
public class VoiceQueryController {
    private final VoiceQueryService queries;private final BulkTodoService bulk;private final AppSettingsService settings;
    public VoiceQueryController(VoiceQueryService queries,BulkTodoService bulk,AppSettingsService settings){this.queries=queries;this.bulk=bulk;this.settings=settings;}
    record Request(@NotBlank @Size(max=255) String transcript) {}
    record Pending(String token,long time,BulkTodoService.Plan plan) {}
    record Reply(String message,Object facts,String token,String updatedTodoId) {}
    @PostMapping("/api/voice-query/preview")
    Reply preview(@Valid @RequestBody Request request,HttpSession session){
        var reply=queries.preview(request.transcript());String token=null;
        synchronized(session){session.removeAttribute("voicePlan");if(reply.plan()!=null){token=UUID.randomUUID().toString();session.setAttribute("voicePlan",new Pending(token,System.currentTimeMillis(),reply.plan()));}}
        return new Reply(reply.message(),reply.facts(),token,null);
    }
    @PostMapping("/api/voice-query/apply")
    Reply apply(@RequestParam String token,HttpSession session){
        Pending pending;synchronized(session){pending=(Pending)session.getAttribute("voicePlan");if(pending==null||!pending.token().equals(token)||System.currentTimeMillis()-pending.time()>600000)throw new IllegalArgumentException("確認が期限切れか実行済みです。");session.removeAttribute("voicePlan");}
        bulk.apply(pending.plan(),settings.load().settings());
        String updated = pending.plan().changes().size() == 1 ? pending.plan().changes().getFirst().id().toString() : null;
        return new Reply("確認したお務めの進捗を変更しました。",null,null,updated);
    }
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Reply> invalid(IllegalArgumentException ex){return ResponseEntity.badRequest().body(new Reply(ex.getMessage(),null,null,null));}
}
