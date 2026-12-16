package com.example.tukumo_tyou;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.containsString;

@SpringBootTest
@AutoConfigureMockMvc(addFilters=false)
class FeatureExpansionTest extends ScopedRegressionTest {
    @Autowired TodoService todos;
    @Autowired BulkTodoService bulk;
    @Autowired OperationJournal journal;
    @Autowired DataTransferService transfer;
    @Autowired MockMvc mvc;
    @Autowired RepeatService repeats;
    @Autowired SharedPageState pageState;
    Todo task(String name){Todo t=new Todo();t.setTaskName(name);t.setDaily(false);t.setDueDate(LocalDate.of(2026,12,20));t.setProgressStatus("NOT_STARTED");todos.create(t);return todos.findById(t.getTodoId());}
    String choice(Todo t){return t.getTodoId()+":"+t.editToken();}

    @Test void memoSurvivesCopyTrashRestoreAndIsEscaped() throws Exception {
        Todo t=task("メモ試験");t.setDetailMemo("<script>alert(1)</script>\n申し送り");todos.update(t);
        Todo saved=todos.findById(t.getTodoId());assertEquals(t.getDetailMemo(),saved.getDetailMemo());
        mvc.perform(get("/todos").param("status","ALL")).andExpect(status().isOk()).andExpect(content().string(containsString("&lt;script&gt;")));
        var result=mvc.perform(get("/todos/{id}/duplicate",t.getTodoId())).andExpect(status().isOk()).andReturn();
        assertEquals(t.getDetailMemo(),((Todo)result.getModelAndView().getModel().get("todo")).getDetailMemo());
        todos.delete(t.getTodoId());assertNull(todos.findById(t.getTodoId()));todos.restore(t.getTodoId());assertEquals(t.getDetailMemo(),todos.findById(t.getTodoId()).getDetailMemo());
    }

    @Test void bulkIsAtomicAndRejectsOutdatedPlans() {
        Todo a=task("A"),b=task("B");
        var plan=bulk.preview(List.of(choice(a),choice(b)),"COMPLETED",null,null,AppSettings.DEFAULTS);
        todos.setPinned(b.getTodoId(),true);
        assertThrows(IllegalArgumentException.class,()->bulk.apply(plan,AppSettings.DEFAULTS));
        assertEquals("NOT_STARTED",todos.findById(a.getTodoId()).getProgressStatus());
    }

    @Test void bulkCompletionAndUndoPreserveCompletionTimeAndDetectOtherChanges() {
        Todo a=task("A");bulk.apply(bulk.preview(List.of(choice(a)),"COMPLETED",null,null,AppSettings.DEFAULTS),AppSettings.DEFAULTS);
        assertNotNull(todos.findById(a.getTodoId()).getCompletedAt());
        long operation=journal.recent().getFirst().id();journal.undo(operation);
        assertEquals("NOT_STARTED",todos.findById(a.getTodoId()).getProgressStatus());assertNull(todos.findById(a.getTodoId()).getCompletedAt());
        todos.setPinned(a.getTodoId(),true);long pin=journal.recent().getFirst().id();todos.updateProgress(a.getTodoId(),"IN_PROGRESS");
        assertThrows(IllegalArgumentException.class,()->journal.undo(pin));
    }

    @Test void deadlinesExcludeDailyAndUndatedAndRespectManagementMode() {
        Todo a=task("A");var plan=bulk.preview(List.of(choice(a)),"SHIFT",null,-2,AppSettings.DEFAULTS);
        assertEquals(a.getDueDate().minusDays(2),plan.changes().getFirst().after());bulk.apply(plan,AppSettings.DEFAULTS);
        Todo b=task("毎日");b.setDaily(true);todos.update(b);b=todos.findById(b.getTodoId());final Todo daily=b;
        assertThrows(IllegalArgumentException.class,()->bulk.preview(List.of(choice(daily)),"DATE",LocalDate.now(),null,AppSettings.DEFAULTS));
        var two=new AppSettings("TWO_STEP","SIMPLE","LIGHT",null,null,null,127,false);
        assertThrows(IllegalArgumentException.class,()->bulk.preview(List.of(choice(todos.findById(a.getTodoId()))),"IN_PROGRESS",null,null,two));
    }

    @Test void csvHandlesQuotesNewlinesAndRejectsInvalidUtf8FormulaAndDates() {
        var rows=CsvImport.parse("\uFEFFお務め名,期限,頻度,詳細メモ\r\n\"確認,点検\",2026-12-20,通常,\"一行\n二行\"\r\n".getBytes(StandardCharsets.UTF_8));
        assertEquals("確認,点検",rows.getFirst().getTaskName());assertEquals("一行\n二行",rows.getFirst().getDetailMemo());
        for(String row:List.of("=1,2026-12-20,通常,","確認,2026-02-30,通常,"))assertThrows(IllegalArgumentException.class,()->CsvImport.parse(("お務め名,期限,頻度,詳細メモ\n"+row).getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class,()->CsvImport.parse(new byte[]{(byte)255}));
    }

    @Test void backupRoundTripAddsWithoutOverwritingAndExcludesSecrets() {
        Todo a=task("保存");a.setDetailMemo("申し送り");todos.update(a);todos.setPinned(a.getTodoId(),true);todos.updateProgress(a.getTodoId(),"COMPLETED");
        byte[] bytes=transfer.exportBackup();String json=new String(bytes,StandardCharsets.UTF_8);
        assertFalse(json.contains("password"));assertFalse(json.contains("ownerId"));assertFalse(json.contains("token"));
        var plan=transfer.restore(bytes);transfer.apply(plan,false,true);
        var restored=todos.search("保存","asc");assertEquals(2,restored.size());
        for(Todo t:restored){assertEquals("申し送り",t.getDetailMemo());assertTrue(t.isPinned());assertNotNull(t.getCompletedAt());}
    }

    @Test void repeatDatesRespectMonthEndWorkdaysAndHolidays() {
        var monthly=new RepeatService.Rule(1,"月末","","MONTH",0,31,LocalDate.of(2026,1,1),LocalDate.of(2026,12,31),true);
        assertTrue(RepeatService.dates(monthly,LocalDate.of(2026,2,1),LocalDate.of(2026,2,28),AppSettings.DEFAULTS,Set.of()).isEmpty());
        var weekdays=new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,62,true);
        var weekly=new RepeatService.Rule(1,"毎週","","WEEK",127,1,LocalDate.of(2026,12,1),LocalDate.of(2026,12,31),true);
        var dates=RepeatService.dates(weekly,LocalDate.of(2026,12,14),LocalDate.of(2026,12,20),weekdays,Set.of("2026-12-15"));
        assertEquals(4,dates.size());assertFalse(dates.contains(LocalDate.of(2026,12,15)));
    }

    @Test void repeatGenerationIsBoundedAndIdempotent() {
        LocalDate today=LocalDate.now(java.time.ZoneId.of("Asia/Tokyo"));
        repeats.create("繰り返し確認","メモ","WEEK",127,1,today,today.plusDays(60));
        long id=repeats.rules().getFirst().id();var plan=repeats.preview(id);
        assertTrue(plan.dates().size()<=30);repeats.apply(plan);
        int count=todos.search("繰り返し確認","asc").size();assertTrue(count>0);repeats.apply(plan);
        assertEquals(count,todos.search("繰り返し確認","asc").size());
        repeats.stop(id);assertThrows(IllegalArgumentException.class,()->repeats.apply(plan));
    }

    @Test void noticeOptionsRoundTripAndBackwardCompatibility() {
        var defaults=SharedPreferences.parse(SharedPreferences.json(SharedPreferences.DEFAULTS));
        assertFalse(defaults.noticeOptions().near());assertEquals(3,defaults.noticeOptions().days());
        var options=new SharedPreferences(defaults.morning(),defaults.evening(),defaults.voice(),defaults.weather(),new SharedPreferences.NoticeOptions(true,true,true,7));
        assertEquals(options,SharedPreferences.parse(SharedPreferences.json(options)));
        assertThrows(IllegalArgumentException.class,()->SharedPreferences.parse(SharedPreferences.json(new SharedPreferences(defaults.morning(),defaults.evening(),defaults.voice(),defaults.weather(),new SharedPreferences.NoticeOptions(true,true,true,100)))));
    }

    @Test void previewViewsRenderAndPlansAreSingleUse() throws Exception {
        Todo a=task("画面確認");var session=new org.springframework.mock.web.MockHttpSession();
        var response=mvc.perform(post("/todos/bulk/preview").session(session).param("selected",choice(a)).param("action","PIN")).andExpect(status().isOk()).andReturn();
        String token=(String)response.getModelAndView().getModel().get("token");
        mvc.perform(post("/todos/bulk/apply").session(session).param("token",token)).andExpect(status().is3xxRedirection());
        long count=journal.recent().size();mvc.perform(post("/todos/bulk/apply").session(session).param("token",token)).andExpect(status().is3xxRedirection());assertEquals(count,journal.recent().size());
        var file=new org.springframework.mock.web.MockMultipartFile("file","test.csv","text/csv","お務め名,期限,頻度,詳細メモ\n確認,,通常,メモ".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/todos/import/preview").file(file).param("format","csv")).andExpect(status().isOk());
        mvc.perform(get("/progress").param("review", "week").param("anchor", "2030-02-01"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("週間進捗")))
                .andExpect(content().string(containsString("2030-01-28〜2030-02-03")))
                .andExpect(content().string(containsString("対象のお務めはありません")))
                .andExpect(content().string(containsString("現在保存されている完了日時の日別件数")));
        mvc.perform(get("/progress").param("review", "month").param("anchor", "2030-02-01")
                        .param("status", "COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("月間進捗")))
                .andExpect(content().string(containsString("2030-02-01〜2030-02-28")))
                .andExpect(content().string(containsString("現在保存されている完了日時の日別件数")));
    }

    @Test void anotherOwnerCannotReadOrMutateFeatureData() {
        Todo original=task("本人だけ");
        var plan=bulk.preview(List.of(choice(original)),"PIN",null,null,AppSettings.DEFAULTS);
        var backup=transfer.restore(transfer.exportBackup());
        long operation=journal.recent().getFirst().id();
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        String username="other-"+UUID.randomUUID().toString().substring(0,12);
        accountFixtures.update("INSERT INTO app_users(username,display_name,password_hash) VALUES (?,'QA','!')",username);
        long owner=accountFixtures.queryForObject("SELECT user_id FROM app_users WHERE username=?",Long.class,username);
        accountFixtures.update("INSERT INTO app_settings(owner_id) VALUES (?)",owner);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(new AccountScope.Principal(owner,username,"",true,0),null,List.of()));
        try {
            assertNull(todos.findById(original.getTodoId()));assertTrue(journal.recent().isEmpty());
            assertThrows(IllegalArgumentException.class,()->bulk.apply(plan,AppSettings.DEFAULTS));
            assertThrows(IllegalArgumentException.class,()->transfer.apply(backup,false));
            assertThrows(IllegalArgumentException.class,()->journal.undo(operation));
        } finally {org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
        assertFalse(todos.findById(original.getTodoId()).isPinned());
    }

    @Test void sharedVersionChangesForMemoAndRepeatRuleWithoutTaskGeneration() {
        Todo item=task("端末共有");String before=pageState.version("todos");
        item.setDetailMemo("追加の申し送り");todos.update(item);assertNotEquals(before,pageState.version("todos"));
        before=pageState.version("todos");LocalDate today=LocalDate.now(java.time.ZoneId.of("Asia/Tokyo"));
        repeats.create("共有する設定","","WEEK",2,1,today,today.plusDays(30));assertNotEquals(before,pageState.version("todos"));
    }
}
