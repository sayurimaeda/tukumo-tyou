package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import com.example.tukumo_tyou.api.HolidayClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters=false)
class GenreIntegrationTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired GenreService genres;
    @Autowired TodoService todos;
    @Autowired TemplateService templates;
    @Autowired ConstructionWorkspace work;
    @Autowired AppSettingsService settings;
    @Autowired DataTransferService backups;
    private final org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
    private final LocalDate start=LocalDate.of(2026,12,15);

    private String enter(String genre) throws Exception {
        var confirmation = mvc.perform(post("/todos/confirm").session(session)
                        .param("taskName","配管購入").param("genreId",genre))
                .andExpect(status().isOk()).andReturn();
        String ticket = (String) confirmation.getModelAndView().getModel().get("createTicket");
        assertNotNull(ticket);
        return (String)mvc.perform(post("/todos").session(session).param("taskName","配管購入")
                        .param("genreId",genre).param("createTicket",ticket))
                .andExpect(redirectedUrl("/todos")).andReturn().getFlashMap().get("suggestedId");
    }

    private TodoTemplate template(String id) {
        var value=new TodoTemplate(null,"配管購入",List.of(new TodoTemplate.Item("施工",false)));
        value.setGenreId(id);
        value.setDetailMemo("雛形のメモ");
        value.setStandardDays(3);
        value.setDayMethod("CALENDAR");
        templates.save(value);
        return value;
    }

    @Test void sameTitleDoesNotHideOfferAndReloadRetainsUnansweredChoice() throws Exception {
        String a=genres.save(null,"資材調達","#852c30"), b=genres.save(null,"工事",null);
        template(a);
        assertNull(enter(a));
        assertNull(enter(b));
        genres.save(a,"調達",null);
        String offer=enter(a);
        assertNotNull(offer);
        mvc.perform(get("/todos")).andExpect(content().string(containsString("今回は登録しない")));
        mvc.perform(post("/templates/suggestion").param("todoId",offer).param("decision","save").param("templateName","調達の雛形"));
        assertEquals(a,templates.findAll().getLast().getGenreId());
        assertNull(enter(a));
        assertNull(enter(a));
        String other=enter(b);
        assertNotNull(other);
        mvc.perform(post("/templates/suggestion").param("todoId",other).param("decision","mute"));
        genres.save(b,"設備",null);
        assertNull(enter(b));
        assertNull(enter(b));
    }

    @Test void unlinkKeepsTasksTrashTemplatesAndChecksImpact() throws Exception {
        String g=genres.save(null,"保守",null);
        template(g);
        enter(g);
        var t=todos.search("","asc").getFirst();
        todos.delete(t.getTodoId());
        assertThrows(IllegalArgumentException.class,()->genres.unlink(g,new GenreService.Impact(0,1)));
        genres.unlink(g,new GenreService.Impact(1,1));
        assertNull(todos.findTrash().getFirst().getGenreId());
        assertNull(templates.findAll().getFirst().getGenreId());
        assertTrue(genres.list().isEmpty());
    }

    @Test void classificationsCannotCrossAccounts() {
        String foreign=genres.save(null,"保守",null);
        createAccountScope();
        assertTrue(genres.list().isEmpty());
        assertThrows(IllegalArgumentException.class,()->genres.save(foreign,"別名",null));
        assertThrows(IllegalArgumentException.class,()->template(foreign));
        assertThrows(IllegalArgumentException.class,()->genres.unlink(foreign,new GenreService.Impact(0,0)));
    }

    @Test void sqlCombinesAllFiltersBeforePagination() throws Exception {
        String g=genres.save(null,"点検",null);
        work.change(0,"site",null,"東棟","","",false,null,null,null,null);
        String site=work.load().data().sites().getFirst().id();
        var template=template(g);
        for(int i=0;i<11;i++) templates.addTodos(template.getTemplateId(),AppSettings.DEFAULTS,
                new TemplateService.Addition(start,null,null,start.plusDays(7),site,"今回",false));
        templates.addTodos(template.getTemplateId(),AppSettings.DEFAULTS);
        var filter=new TodoService.Filters(g,site,"DUE");
        var page=todos.searchPage("施工","asc","INCOMPLETE",start,2,filter);
        assertEquals(11,page.total());
        assertEquals(1,page.todos().size());
        assertEquals(1,todos.searchPage("","asc","ALL",start,1,new TodoService.Filters(g,"NONE","NONE")).total());
        mvc.perform(get("/todos").param("genre",g).param("site",site).param("frequency","DUE").param("page","2"))
            .andExpect(status().isOk()).andExpect(content().string(containsString("東棟")))
            .andExpect(content().string(containsString("genre="+g)));
    }

    @Test void workdayEstimateIncludesFirstWorkDayAndHonorsOverrides() {
        HolidayClient holidays=mock(HolidayClient.class);
        when(holidays.getHolidays(any(),any())).thenReturn(Map.of("2026-12-16","休み"));
        var calculator=new WorkPeriod(holidays);
        var config=new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,62,true,
                Map.of("2026-12-15",false,"2026-12-19",true));
        assertEquals(new WorkPeriod.Estimate(start.plusDays(4),true),calculator.calculate(start,3,"WORK",config));
        assertEquals(start,calculator.calculate(start,1,"CALENDAR",config).end());
        assertThrows(IllegalArgumentException.class,()->calculator.calculate(start,1,"WORK",
                new AppSettings("THREE_STEP","SIMPLE","LIGHT",null,null,null,0)));
    }

    @Test void periodIsIndependentOfDeadlineAndOriginalTemplate() throws Exception {
        var value=template(genres.save(null,"設備",null));
        var path="/templates/"+value.getTemplateId();
        mvc.perform(get(path+"/estimate").param("start","2026-12-31").param("days","3"))
            .andExpect(jsonPath("$.end").value("2027-01-02"));
        mvc.perform(post(path+"/add").param("start","2026-12-31").param("days","3")
                .param("dueDate","2027-01-10").param("memo","今回")).andExpect(redirectedUrl("/todos"));
        var date=LocalDate.of(2027,1,1);
        var task=todos.search("施工","asc",date,date).getFirst();
        assertEquals(date.plusDays(1),task.getWorkEnd());
        assertEquals(date.plusDays(9),task.getDueDate());
        assertNull(task.getStartsAt());
        assertEquals("今回",task.getDetailMemo());
        assertEquals("雛形のメモ",templates.find(value.getTemplateId()).getDetailMemo());
        mvc.perform(post(path+"/add").param("start",start.toString()).param("workEnd","2026-12-21"))
            .andExpect(redirectedUrl("/templates#template-list"));
        assertEquals(1,todos.search("施工","asc").size());
        mvc.perform(post(path+"/add").param("start",start.toString()).param("workEnd","2026-12-21").param("acceptEnd","true"))
            .andExpect(redirectedUrl("/todos"));
        assertEquals(2,todos.search("施工","asc").size());
    }

    @Test void backupRemapsBothLinksAndPreservesPeriod() {
        String g=genres.save(null,"配管","#558877");
        var value=template(g);
        templates.addTodos(value.getTemplateId(),AppSettings.DEFAULTS,new TemplateService.Addition(start,null,null,null,null,null,false));
        byte[] bytes=backups.exportBackup();
        createAccountScope();
        backups.apply(backups.restore(bytes),false);
        var restored=todos.search("","asc").getFirst();
        assertNotEquals(g,restored.getGenreId());
        assertEquals("配管",genres.list().get(restored.getGenreId()).name());
        assertEquals(restored.getGenreId(),templates.findAll().getFirst().getGenreId());
        assertEquals(start.plusDays(2),restored.getWorkEnd());
        assertEquals(3,templates.findAll().getFirst().getStandardDays());
        assertTrue(backups.restore(bytes).alreadyRestored());
    }

    @Test void reportIsOptionalAndPreservesNotes() throws Exception {
        work.change(0,"note",null,null,null,null,false,null,start.toString(),null,new ConstructionWorkspace.Note("引継ぎ用","記録"));
        for(boolean enabled:new boolean[]{false,true,false,true}) {
            var loaded=settings.load();
            var current=settings.sharedView(loaded);
            var p=current.preferences();
            assertTrue(settings.saveShared(loaded.settings(),loaded.buttonStyle(),loaded,current.revision(),
                new SharedPreferences(p.morning(),p.evening(),p.voice(),p.weather(),p.noticeOptions(),true,enabled),false));
            var page=mvc.perform(get("/progress").param("workDate",start.toString())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(enabled,page.contains("引継ぎ用"));
            assertEquals(enabled,page.contains("biz-report-build"));
        }
    }

    @Test void oldApiEditsRetainClassifiedPeriodAndDetectStaleRequests() throws Exception {
        String id=genres.save(null,"工事",null);
        templates.addTodos(template(id).getTemplateId(),AppSettings.DEFAULTS,
                new TemplateService.Addition(start,null,null,null,null,null,false));
        var task=todos.search("施工","asc").getFirst();
        String body=SharedPreferences.json(Map.of("taskName","工程確認","editRevision",task.editToken()));
        String path="/api/todos/"+task.getTodoId();
        mvc.perform(put(path).contentType("application/json").content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.genreId").value(id)).andExpect(jsonPath("$.workEnd").value("2026-12-17"));
        mvc.perform(put(path).contentType("application/json").content(body)).andExpect(status().isConflict());
    }

    @Test void calendarReceivesSpanningPeriodsAndDistinctDeadline() throws Exception {
        String g=genres.save(null,"設備","#4488aa");
        templates.addTodos(template(g).getTemplateId(),AppSettings.DEFAULTS,
                new TemplateService.Addition(start,35,null,start.plusDays(50),null,null,false));
        mvc.perform(get("/api/todos").param("from","2027-01-01").param("to","2027-01-07"))
                .andExpect(jsonPath("$[0].scheduledDate").value("2026-12-15"))
                .andExpect(jsonPath("$[0].workEnd").value("2027-01-18"))
                .andExpect(jsonPath("$[0].dueDate").value("2027-02-03"));
        mvc.perform(get("/calendar").param("year","2027").param("month","1"))
                .andExpect(content().string(containsString("drawCalendarPeriods(todos)")))
                .andExpect(content().string(containsString("#4488aa")))
                .andExpect(content().string(containsString("period-detail")));
    }

    @Test void unownedGenreIsRejectedBeforeCreation() throws Exception {
        var foreign=genres.save(null,"保守",null);
        createAccountScope();
        mvc.perform(post("/todos").param("taskName","点検").param("genreId",foreign))
                .andExpect(status().isBadRequest());
        assertTrue(todos.search("","asc").isEmpty());
    }
}
