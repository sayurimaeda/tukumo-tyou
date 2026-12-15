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

@SpringBootTest
@AutoConfigureMockMvc(addFilters=false)
class BusinessSchedulingTest extends ScopedRegressionTest {
    @Autowired TodoService todos;
    @Autowired SchedulingService scheduling;
    @Autowired AppSettingsService settings;
    @Autowired DataTransferService transfer;
    @Autowired MockMvc mvc;
    Todo draft(String name,String start,String end){
        Todo t=new Todo();t.setTaskName(name);t.setDaily(false);t.setProgressStatus("NOT_STARTED");
        t.setStartsAt(start==null?null:LocalDateTime.parse(start));t.setEndsAt(end==null?null:LocalDateTime.parse(end));return t;
    }
    Todo save(Todo t){todos.createScheduled(t,false,null);return todos.findById(t.getTodoId());}
    String revision(){return settings.sharedView(settings.load()).revision();}

    @Test void crossMidnightAndExclusiveEndAreIndependentOfDeadline(){
        Todo t=draft("night","2028-02-29T23:00","2028-03-01T01:00");t.setDueDate(LocalDate.of(2028,3,5));t=save(t);
        assertTrue(t.occursOn(LocalDate.of(2028,2,29)));assertTrue(t.occursOn(LocalDate.of(2028,3,1)));
        assertFalse(t.occursOn(LocalDate.of(2028,3,2)));assertEquals(LocalDate.of(2028,3,5),t.getDueDate());
        assertEquals(1,todos.search("night","asc",LocalDate.of(2028,3,1),LocalDate.of(2028,3,1)).size());
        Todo boundary=draft("boundary","2028-03-01T01:00","2028-03-01T02:00");assertTrue(scheduling.conflicts(boundary).isEmpty());
    }
    @Test void invalidAndMissingTimesDoNotWrite(){
        for(Todo t:List.of(draft("half","2026-12-20T10:00",null),draft("equal","2026-12-20T10:00","2026-12-20T10:00"),draft("reverse","2026-12-21T10:00","2026-12-20T10:00")))
            assertThrows(IllegalArgumentException.class,()->todos.createScheduled(t,false,null));
        assertEquals(0,todos.countForBackup());assertTrue(save(draft("untimed",null,null)).isValidSchedule());
    }
    @Test void overlapsNeedConfirmationAndChangedConflictsInvalidateIt(){
        Todo original=save(draft("original","2026-12-20T10:00","2026-12-20T12:00"));
        Todo next=draft("next","2026-12-20T11:00","2026-12-20T13:00");
        next.setTodoId(original.getTodoId()); // A create request must not exclude an existing row by supplying its ID.
        var preview=assertThrows(SchedulingService.ConfirmationRequired.class,()->todos.createScheduled(next,false,null));
        assertEquals("original",preview.conflicts.getFirst().name());assertEquals(1,todos.countForBackup());
        todos.setPinned(original.getTodoId(),true);
        assertThrows(SchedulingService.ConfirmationRequired.class,()->todos.createScheduled(next,true,preview.revision));
        var refreshed=assertThrows(SchedulingService.ConfirmationRequired.class,()->todos.createScheduled(next,false,null));
        todos.createScheduled(next,true,refreshed.revision);assertEquals(2,todos.countForBackup());
    }
    @Test void staleEditorCannotOverwriteAnotherUpdate(){
        Todo current=save(draft("edit","2026-12-20T10:00","2026-12-20T11:00"));String old=current.editToken();
        todos.setPinned(current.getTodoId(),true);current.setTaskName("stale");
        assertEquals(TodoService.STALE,todos.updateScheduled(current,old,AppSettings.DEFAULTS,false,null));
        assertEquals("edit",todos.findById(current.getTodoId()).getTaskName());
    }
    @Test void dayOverridesWinAndStaleSettingsAreRejected(){
        LocalDate sunday=LocalDate.of(2027,1,3);String old=revision();settings.setDayOverride(sunday,"WORK",old);
        assertTrue(settings.load().settings().worksOn(sunday,true));
        assertThrows(IllegalArgumentException.class,()->settings.setDayOverride(sunday,"OFF",old));
        settings.setDayOverride(sunday,"OFF",revision());assertFalse(settings.load().settings().worksOn(sunday,false));
        settings.setDayOverride(sunday,"DEFAULT",revision());assertFalse(settings.load().settings().dayOverrides().containsKey(sunday.toString()));
    }
    @Test void backupV3RetainsTimesAndDateExceptions(){
        save(draft("backup","2026-12-31T23:00","2027-01-01T01:00"));settings.setDayOverride(LocalDate.of(2027,1,1),"WORK",revision());
        var plan=transfer.restore(transfer.exportBackup());assertEquals(4,plan.data().version());
        assertEquals(LocalDateTime.of(2027,1,1,1,0),plan.data().tasks().getFirst().endsAt());
        assertEquals(Boolean.TRUE,plan.data().settings().dayOverrides().get("2027-01-01"));
        transfer.apply(plan,true,true);assertEquals(2,todos.countForBackup());
    }
    @Test void modifiedScreensAndConflictConfirmationRender()throws Exception{
        save(draft("overlap","2026-12-20T10:00","2026-12-20T12:00"));
        for(String url:List.of("/","/todos","/todos/new","/calendar","/settings"))mvc.perform(get(url)).andExpect(status().isOk());
        mvc.perform(post("/todos").param("taskName","new").param("daily","false").param("progressStatus","NOT_STARTED")
            .param("startsAt","2026-12-20T11:00").param("endsAt","2026-12-20T13:00")).andExpect(status().isConflict());
        assertEquals(1,todos.countForBackup());
    }
}
