package com.example.tukumo_tyou;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters=false)
class BusinessSafetyTest extends ScopedRegressionTest {
    @Autowired TodoService todos;@Autowired SchedulingService scheduling;@Autowired OperationJournal journal;
    @Autowired AppSettingsService settings;@Autowired DataTransferService transfer;@Autowired BulkTodoService bulk;
    @Autowired MockMvc mvc;
    Todo task(String name){Todo t=new Todo();t.setTaskName(name);t.setDaily(false);t.setProgressStatus("NOT_STARTED");todos.create(t);return todos.findById(t.getTodoId());}

    @Test void markupIsEscapedAndSqlTextCannotChangeSearchScope()throws Exception {
        task("<script>alert('qa')</script>");
        mvc.perform(get("/todos")).andExpect(content().string(containsString("&lt;script&gt;"))).andExpect(content().string(not(containsString("<script>alert('qa')</script>"))));
        assertTrue(todos.search("' OR 1=1 --","asc").isEmpty());
        assertEquals(1,todos.countForBackup());
    }
    @Test void foreignTasksHistorySettingsAndOverlapStayPrivate()throws Exception {
        long own=AccountScope.id();String other="foreign-"+UUID.randomUUID().toString().substring(0,16);
        accountFixtures.update("INSERT INTO app_users(username,display_name,password_hash) VALUES (?,'QA','!')",other);
        long foreign=accountFixtures.queryForObject("SELECT user_id FROM app_users WHERE username=?",Long.class,other);
        accountFixtures.update("INSERT INTO todos(owner_id,task_name,is_daily,progress_status,starts_at,ends_at) VALUES (?,'foreign-secret',false,'NOT_STARTED','2027-01-01 09:00','2027-01-01 12:00')",foreign);
        var id=accountFixtures.queryForObject("SELECT todo_id FROM todos WHERE owner_id=?",java.math.BigInteger.class,foreign);
        assertNull(todos.findById(id));assertEquals(0,todos.updateProgress(id,"COMPLETED"));
        Todo draft=task("own");draft.setStartsAt(LocalDateTime.of(2027,1,1,10,0));draft.setEndsAt(LocalDateTime.of(2027,1,1,11,0));
        assertTrue(scheduling.conflicts(draft).isEmpty());assertTrue(journal.recent().stream().allMatch(e->!e.taskName().contains("foreign")));
        assertEquals(own,AccountScope.id());assertTrue(settings.load().settings().dayOverrides().isEmpty());
        mvc.perform(get("/api/todos/{id}",id)).andExpect(status().isNotFound());
    }
    @Test void malformedOversizedAndFutureBackupsDoNotWrite(){
        for(byte[] bytes:List.of(new byte[1048577],"[]".getBytes(),"{\"version\":999,\"tasks\":[],\"templates\":[]}".getBytes()))
            assertThrows(IllegalArgumentException.class,()->transfer.restore(bytes));
        assertThrows(IllegalArgumentException.class,()->transfer.csv(new byte[1048577]));
        assertThrows(IllegalArgumentException.class,()->transfer.csv("お務め名,期限,頻度,詳細メモ\n\"broken".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(0,todos.countForBackup());
    }
    @Test void staleBulkAndUndoLeaveEveryOtherRowUnchanged(){
        Todo a=task("a"),b=task("b");var plan=bulk.preview(List.of(a.getTodoId()+":"+a.editToken(),b.getTodoId()+":"+b.editToken()),"COMPLETED",null,null,AppSettings.DEFAULTS);
        todos.setPinned(b.getTodoId(),true);assertThrows(IllegalArgumentException.class,()->bulk.apply(plan,AppSettings.DEFAULTS));
        assertEquals("NOT_STARTED",todos.findById(a.getTodoId()).getProgressStatus());
        long operation=journal.recent().stream().filter(e->e.kind().equals("PIN")).findFirst().orElseThrow().id();
        todos.updateProgress(b.getTodoId(),"IN_PROGRESS");assertThrows(IllegalArgumentException.class,()->journal.undo(operation));
        assertEquals("IN_PROGRESS",todos.findById(b.getTodoId()).getProgressStatus());
    }
    @Test void leapMonthEndAndYearBoundaryUseFixedDates(){
        for(int year:List.of(2027,2028))for(int day:List.of(29,30,31)){
            LocalDate start=LocalDate.of(year,2,1);var skip=new RepeatService.Rule(0,"date","","MONTH",0,day,start,null,true,false,"SKIP",0);
            var clamp=new RepeatService.Rule(0,"date","","MONTH",0,day,start,null,true,false,"END",0);
            assertEquals(day<=start.lengthOfMonth()?1:0,RepeatService.dates(skip,start,start.withDayOfMonth(start.lengthOfMonth()),AppSettings.DEFAULTS,Set.of()).size());
            assertEquals(List.of(start.withDayOfMonth(Math.min(day,start.lengthOfMonth()))),RepeatService.dates(clamp,start,start.withDayOfMonth(start.lengthOfMonth()),AppSettings.DEFAULTS,Set.of()));
        }
        Todo t=task("deadline");t.setDueDate(LocalDate.of(2026,12,31));
        assertFalse(AppSettings.DEFAULTS.matchesFilter(t,"OVERDUE",LocalDate.of(2026,12,31)));
        assertTrue(AppSettings.DEFAULTS.matchesFilter(t,"OVERDUE",LocalDate.of(2027,1,1)));
    }
    @Test void explicitDateExceptionsControlRepeatEvenOnHolidays(){
        LocalDate day=LocalDate.of(2027,1,1);
        var work=new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,0,true,Map.of(day.toString(),true));
        var off=new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,127,false,Map.of(day.toString(),false));
        var rule=new RepeatService.Rule(0,"date","","WEEK",127,1,day,day,true,true,"SKIP",0);
        assertEquals(List.of(day),RepeatService.dates(rule,day,day,work,Set.of(day.toString())));
        assertTrue(RepeatService.dates(rule,day,day,off,Set.of()).isEmpty());
    }
    @Test void apiRequiresRevisionForUntimedTasksAndRejectsLaterOverwrite()throws Exception {
        Todo t=task("api-edit");String endpoint="/api/todos/"+t.getTodoId();
        mvc.perform(put(endpoint).contentType("application/json").content("{\"taskName\":\"changed\"}")).andExpect(status().isConflict());
        String body="{\"taskName\":\"changed\",\"editRevision\":\""+t.editToken()+"\"}";
        mvc.perform(put(endpoint).contentType("application/json").content(body)).andExpect(status().isOk());
        mvc.perform(put(endpoint).contentType("application/json").content(body)).andExpect(status().isConflict());
        assertEquals("changed",todos.findById(t.getTodoId()).getTaskName());
    }
}
