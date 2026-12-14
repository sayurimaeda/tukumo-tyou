package com.example.tukumo_tyou;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters=false)
class FeatureQualityTest extends ScopedRegressionTest {
    @Autowired RepeatService repeats;@Autowired DataTransferService transfer;@Autowired OperationJournal journal;
    @Autowired TodoService todos;@Autowired BulkTodoService bulk;@Autowired VoiceQueryService voice;@Autowired MockMvc mvc;
    @Autowired AppSettingsService settings;
    Todo task(String name){Todo t=new Todo();t.setTaskName(name);t.setDaily(false);t.setProgressStatus("NOT_STARTED");todos.create(t);return todos.findById(t.getTodoId());}

    @Test void noEndAndMonthEndChoiceAndWorkdayOverride(){
        var rule=new RepeatService.Rule(1,"月末","","MONTH",0,31,LocalDate.of(2026,1,1),null,true,false,"END",0);
        var noWork=new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,0,true);
        assertEquals(List.of(LocalDate.of(2026,2,28)),RepeatService.dates(rule,LocalDate.of(2026,2,1),LocalDate.of(2026,2,28),noWork,Set.of("2026-02-28")));
    }

    @Test void futureWindowAndRuleEditPreserveCreatedInstancesAndInvalidatePreview(){
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Tokyo"));
        long id=repeats.create(new RepeatService.Rule(0,"継続","","WEEK",127,1,today,null,true,false,"SKIP",0));
        var plan=repeats.preview(id,today.plusMonths(2));repeats.apply(plan);int count=todos.search("継続","asc").size();
        var old=repeats.rules().getFirst();
        repeats.edit(new RepeatService.Rule(id,"変更後","","WEEK",127,1,today,null,true,false,"SKIP",old.version()));
        assertThrows(IllegalArgumentException.class,()->repeats.apply(plan));
        assertEquals(count,todos.search("継続","asc").size());assertTrue(repeats.preview(id,today.plusMonths(2)).dates().isEmpty());
        assertThrows(IllegalArgumentException.class,()->repeats.preview(id,today.minusDays(1)));
    }

    @Test void v2BacksUpRulesAndStopsReplayButV1StillLoads(){
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Tokyo"));task("復元");
        long id=repeats.create(new RepeatService.Rule(0,"繰り返し復元","","WEEK",127,1,today,null,true,false,"END",0));
        repeats.apply(repeats.preview(id));byte[] bytes=transfer.exportBackup();var plan=transfer.restore(bytes);
        assertEquals(3,plan.data().version());assertFalse(plan.data().rules().isEmpty());assertFalse(plan.duplicates().isEmpty());
        assertThrows(IllegalArgumentException.class,()->transfer.apply(plan,false));
        transfer.apply(plan,false,true);assertTrue(transfer.restore(bytes).alreadyRestored());
        assertThrows(IllegalArgumentException.class,()->transfer.apply(plan,false,true));
        var restored=repeats.rules().getFirst();assertTrue(repeats.preview(restored.id()).dates().isEmpty());
        var v1=new DataTransferService.Backup(1,List.of(),List.of(),null,null,null);
        assertEquals(1,transfer.restore(JsonMapper.builder().build().writeValueAsBytes(v1)).data().version());
    }

    @Test void historyShowsBeforeAfterBatchReasonAndFilters()throws Exception{
        Todo task=task("履歴詳細");var plan=bulk.preview(List.of(task.getTodoId()+":"+task.editToken()),"COMPLETED",null,null,AppSettings.DEFAULTS);bulk.apply(plan,AppSettings.DEFAULTS);
        var entry=journal.recent("PROGRESS",LocalDate.now(ZoneId.of("Asia/Tokyo")),null).getFirst();
        assertNotNull(entry.batchId());assertTrue(entry.before().contains("未着手"));assertTrue(entry.after().contains("完了"));assertTrue(entry.canUndo());
        todos.setPinned(task.getTodoId(),true);
        assertFalse(journal.recent("PROGRESS",null,null).getFirst().canUndo());
        assertTrue(journal.recent("PROGRESS",null,null).getFirst().reason().contains("後続"));
        mvc.perform(get("/todos").param("historyKind","PROGRESS")).andExpect(status().isOk());
    }

    @Test void voiceChangeIsOnlyAPreviewAndAmbiguousNamesAreRejected(){
        Todo task=task("資材確認");var reply=voice.preview("資材確認を完了");assertNotNull(reply.plan());
        assertEquals("NOT_STARTED",todos.findById(task.getTodoId()).getProgressStatus());
        todos.setPinned(task.getTodoId(),true);assertThrows(IllegalArgumentException.class,()->bulk.apply(reply.plan(),AppSettings.DEFAULTS));
        task("資材確認");assertNull(voice.preview("資材確認を完了").plan());
        task("資材確認のお務め");assertNull(voice.preview("資材確認のお務めを完了").plan());
    }

    @Test void voiceReadQueriesAndTemplateFormsRender()throws Exception{
        assertNotNull(voice.preview("明日のお務め").facts());assertNotNull(voice.preview("来週のお務め").facts());
        assertNotNull(voice.preview("期限超過のお務め").facts());assertNotNull(voice.preview("2026-12-20のお務め").facts());
        assertThrows(IllegalArgumentException.class,()->voice.preview("2026-02-30のお務め"));
        long id=repeats.create(new RepeatService.Rule(0,"画面確認","","WEEK",2,1,LocalDate.now(ZoneId.of("Asia/Tokyo")),null,true,false,"END",0));
        mvc.perform(get("/todos")).andExpect(status().isOk());
        mvc.perform(post("/todos/repeat/{id}/preview",id)).andExpect(status().isOk());
    }

    @Test void voiceConfirmationTokenIsSingleUseAndPreviewDoesNotWrite()throws Exception{
        Todo t=task("声の確認");var session=new org.springframework.mock.web.MockHttpSession();
        var result=mvc.perform(post("/api/voice-query/preview").session(session).contentType("application/json").content("{\"transcript\":\"声の確認を完了\"}")).andExpect(status().isOk()).andReturn();
        String token=JsonMapper.builder().build().readTree(result.getResponse().getContentAsString()).path("token").asString();
        assertFalse(token.isBlank());assertEquals("NOT_STARTED",todos.findById(t.getTodoId()).getProgressStatus());
        mvc.perform(post("/api/voice-query/apply").session(session).param("token",token)).andExpect(status().isOk());
        assertEquals("COMPLETED",todos.findById(t.getTodoId()).getProgressStatus());
        mvc.perform(post("/api/voice-query/apply").session(session).param("token",token)).andExpect(status().isBadRequest());
    }

    @Test void v1PreferencesWithoutNewOptionsAndMalformedV2AreHandled(){
        var mapper=JsonMapper.builder().build();
        var legacy=new DataTransferService.Backup(1,List.of(),List.of(),null,null,SharedPreferences.DEFAULTS);
        String text=mapper.writeValueAsString(legacy).replaceAll(",\"noticeOptions\":\\{[^}]*\\}","");
        assertEquals(3,transfer.restore(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)).data().preferences().noticeOptions().days());
        assertThrows(IllegalArgumentException.class,()->transfer.restore("{\"version\":2,\"tasks\":[],\"templates\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test void homeCompanionSelectionPreservesOtherSettingsAndChecksRevision()throws Exception{
        var before=settings.load();String revision=settings.sharedView(before).revision();
        mvc.perform(post("/onboarding/companion").param("companionCode","sealed").param("revision",revision)).andExpect(status().is3xxRedirection());
        var after=settings.load();assertEquals("sealed",after.settings().companionCode());assertEquals(before.settings().workdayMask(),after.settings().workdayMask());
        mvc.perform(post("/onboarding/companion").param("companionCode","kappa").param("revision",revision)).andExpect(status().is3xxRedirection());
        assertEquals("sealed",settings.load().settings().companionCode());
    }

    @Test void datedDailyTasksRemainVisibleLikeExistingHomeEvenOnNonWorkingDays(){
        accountFixtures.update("UPDATE app_settings SET workday_mask=0 WHERE owner_id=?",AccountScope.id());
        Todo t=task("日付付き毎日");t.setDaily(true);t.setDueDate(LocalDate.now(ZoneId.of("Asia/Tokyo")).plusDays(1));todos.update(t);
        assertEquals(1,voice.preview("明日のお務め").facts().get("total"));
    }

    @Test void restoringSettingsRequiresExplicitSelectionAndRejectsAStaleRevision(){
        var loaded=settings.load();var original=loaded.settings();
        var saved=new AppSettings(original.progressMode(),original.displayMode(),"DARK",original.backgroundKey(),original.companionCode(),original.themeColor(),62,true);
        settings.save(saved,loaded.buttonStyle(),loaded);byte[] bytes=transfer.exportBackup();
        loaded=settings.load();settings.save(original,loaded.buttonStyle(),loaded);
        var plan=transfer.restore(bytes);transfer.apply(plan,true,true);
        assertEquals(62,settings.load().settings().workdayMask());assertEquals("DARK",settings.load().settings().brightnessMode());
        task("別のバックアップ");var stale=transfer.restore(transfer.exportBackup());
        loaded=settings.load();settings.save(original,loaded.buttonStyle(),loaded);
        assertThrows(IllegalArgumentException.class,()->transfer.apply(stale,true,true));
        assertEquals(original.workdayMask(),settings.load().settings().workdayMask());
    }
}
