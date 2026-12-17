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
    @Autowired ConstructionWorkspace construction;
    @Autowired VoiceQueryService voiceQueries;
    @org.springframework.test.context.bean.override.mockito.MockitoBean OpenMeteo openMeteo;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.example.tukumo_tyou.api.HolidayClient holidayClient;
    Todo task(String name){Todo t=new Todo();t.setTaskName(name);t.setDaily(false);t.setProgressStatus("NOT_STARTED");todos.create(t);return todos.findById(t.getTodoId());}

    @Test
    void periodProgressUsesExistingBoundariesAndIsolatesOwners() throws Exception {
        LocalDate anchor = LocalDate.of(2030, 2, 1);
        periodTask("前週のお務め", "COMPLETED", LocalDate.of(2030, 1, 27));
        periodTask("週初のお務め", "COMPLETED", LocalDate.of(2030, 1, 28));
        periodTask("月初のお務め", "IN_PROGRESS", anchor);
        periodTask("週末のお務め", "NOT_STARTED", LocalDate.of(2030, 2, 3));
        periodTask("翌週のお務め", "NOT_STARTED", LocalDate.of(2030, 2, 4));
        periodTask("月末のお務め", "NOT_STARTED", LocalDate.of(2030, 2, 28));
        periodTask("翌月のお務め", "COMPLETED", LocalDate.of(2030, 3, 1));

        var controller = new ProgressController(todos);
        for (String mode : List.of("TWO_STEP", "THREE_STEP")) {
            var preferences = new AppSettings(mode, "SIMPLE", "LIGHT", null, null, null, 0);
            var week = new org.springframework.ui.ExtendedModelMap();
            controller.progress("COMPLETED", week, "week", anchor, preferences);
            assertEquals(LocalDate.of(2030, 1, 28), week.get("reviewFrom"));
            assertEquals(LocalDate.of(2030, 2, 3), week.get("reviewTo"));
            assertEquals(3, week.get("reviewTotal"));
            assertEquals(1L, week.get("reviewCompleted"));
            assertEquals(33L, week.get("reviewPercent"));
            assertEquals("TWO_STEP".equals(mode) ? 0L : 1L, week.get("reviewInProgress"));
        }

        assertPeriod("month", anchor, 4, 0, 0);
        assertPeriod("month", LocalDate.of(2030, 3, 1), 1, 1, 100);
        assertPeriod("week", LocalDate.of(2030, 4, 1), 0, 0, 0);
        var allStatuses = new org.springframework.ui.ExtendedModelMap();
        var completedOnly = new org.springframework.ui.ExtendedModelMap();
        controller.progress("ALL", allStatuses, "week", anchor, AppSettings.DEFAULTS);
        controller.progress("COMPLETED", completedOnly, "week", anchor, AppSettings.DEFAULTS);
        assertNotEquals(allStatuses.get("todos"), completedOnly.get("todos"));
        for (String field : List.of("reviewAnchor", "reviewFrom", "reviewTo", "reviewTotal", "reviewCompleted", "reviewPercent",
                "progressPercent")) {
            assertEquals(allStatuses.get(field), completedOnly.get(field), field);
        }

        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var original = context.getAuthentication();
        createAccountScope();
        try {
            periodTask("別の利用者のお務め", "COMPLETED", anchor);
            assertPeriod("week", anchor, 1, 1, 100);
            assertPeriod("month", anchor, 1, 1, 100);
        } finally {
            context.setAuthentication(original);
        }
        assertPeriod("week", anchor, 3, 1, 33);
    }

    private void periodTask(String name, String status, LocalDate date) {
        var todo = new Todo();
        todo.setTaskName(name);
        todo.setProgressStatus(status);
        todo.setScheduledDate(date);
        todos.create(todo);
    }

    private void assertPeriod(String mode, LocalDate anchor, int total, long completed, long percent) {
        var model = new org.springframework.ui.ExtendedModelMap();
        new ProgressController(todos).progress(null, model, mode, anchor, AppSettings.DEFAULTS);
        assertEquals(total, model.get("reviewTotal"));
        assertEquals(completed, model.get("reviewCompleted"));
        assertEquals(percent, model.get("reviewPercent"));
    }

    @Test void timeGridRendersWeatherAfterReplacingCalendarCells() throws Exception {
        String calendar = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/calendar.html"));
        String weather = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/weather.js"));
        assertTrue(calendar.contains("document.dispatchEvent(new Event('calendar-grid-updated'))"));
        assertTrue(weather.contains("document.addEventListener(\"calendar-grid-updated\""));
        assertTrue(weather.contains("calendar.querySelectorAll(\".time-grid-day[data-date]\")"));
        assertTrue(calendar.contains("scheduledDate=${day}"));
        int render = calendar.indexOf("async function renderTimeGrid");
        int readDates = calendar.indexOf("const dates=", render);
        assertTrue(render >= 0 && readDates > render && readDates < calendar.indexOf("grid.replaceChildren()", render));
        assertTrue(calendar.indexOf("grid.replaceChildren()") < calendar.indexOf("calendar-grid-updated"));
    }

    @Test void calendarDatePrefillsPlannedDateWithoutSettingDeadline() throws Exception {
        mvc.perform(get("/todos/new").param("scheduledDate", "2026-12-20"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"scheduledDate\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("value=\"2026-12-20\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"dueDate\"")));
    }

    @Test void voiceSiteQueriesRequireExactUniqueSiteAndFilterByDate() {
        construction.change(construction.load().revision(),"site",null,"音声現場","音声地域","",false,null,null,null,null);
        String siteId=construction.load().data().sites().stream().filter(s->s.name().equals("音声現場")).findFirst().orElseThrow().id();
        Todo planned=new Todo();planned.setTaskName("音声の予定");planned.setScheduledDate(LocalDate.of(2026,12,20));planned.setDaily(false);planned.setProgressStatus("NOT_STARTED");todos.create(planned);
        construction.change(construction.load().revision(),"assign",siteId,null,null,null,false,planned.getTodoId().toString(),null,null,null);
        var all=voiceQueries.preview("音声現場の現場のお務め");
        assertTrue(all.message().contains("1件"));assertEquals("音声の予定",((java.util.List<java.util.Map<String,Object>>)all.facts().get("tasks")).getFirst().get("taskName"));
        var dated=voiceQueries.preview("2026-12-20の音声現場の現場の予定");assertTrue(dated.message().contains("1件"));
        assertTrue(voiceQueries.preview("2026-12-21の音声現場の現場の予定").message().contains("0件"));
        construction.change(construction.load().revision(),"site",null,"音声現場","別地域","",false,null,null,null,null);
        assertTrue(voiceQueries.preview("音声現場の現場のお務め").message().contains("複数"));
        assertTrue(voiceQueries.preview("存在しない現場の現場のお務め").message().contains("見つかりません"));
        assertTrue(voiceQueries.preview("音声現場っぽい現場のお務め").facts()==null,"曖昧な認識結果は対象を推測しない");
    }

    @Test void voiceSiteWeatherUsesSelectedRegionAndReportsProviderFailure() {
        String region="QA-voice-"+UUID.randomUUID();
        construction.change(construction.load().revision(),"site",null,"天気現場",region,"",false,null,null,null,null);
        var place=new SharedPreferences.Site(region,35.123,139.456);
        var day=new OpenMeteo.Day(LocalDate.now(WeatherService.TOKYO),"晴れ","☀️",20d,10d,0d,3d);
        var forecast=new OpenMeteo.Forecast(java.time.Instant.now(),null,List.of(day));
        org.mockito.Mockito.when(openMeteo.search(region)).thenReturn(List.of(place));
        org.mockito.Mockito.when(openMeteo.forecast(org.mockito.ArgumentMatchers.anyDouble(),org.mockito.ArgumentMatchers.anyDouble(),org.mockito.ArgumentMatchers.any()))
                .thenReturn(forecast);
        assertTrue(voiceQueries.preview("天気現場の現場の天気").facts().toString().contains("晴れ"));
        String failedRegion=region+"-failure";construction.change(construction.load().revision(),"site",null,"失敗現場",failedRegion,"",false,null,null,null,null);
        org.mockito.Mockito.when(openMeteo.search(failedRegion)).thenReturn(List.of(new SharedPreferences.Site(failedRegion,35.124,139.457)));
        org.mockito.Mockito.when(openMeteo.forecast(org.mockito.ArgumentMatchers.eq(35.124),org.mockito.ArgumentMatchers.eq(139.457),org.mockito.ArgumentMatchers.any()))
                .thenThrow(new IllegalStateException("simulated provider failure"));
        assertTrue(voiceQueries.preview("失敗現場の現場の天気").message().contains("取得できません"));
    }

    @Test void voiceAvailabilityUsesWorkHoursBreakAppointmentsAndHolidayOverride() {
        LocalDate date=LocalDate.now(WeatherService.TOKYO).plusDays(1);
        var loaded=settings.load();var previous=loaded.settings();var overrides=new java.util.HashMap<>(previous.dayOverrides());overrides.put(date.toString(),true);
        var working=new AppSettings(previous.progressMode(),previous.displayMode(),previous.brightnessMode(),previous.backgroundKey(),previous.companionCode(),previous.themeColor(),previous.workdayMask(),true,overrides);
        var shared=settings.sharedView(loaded);
        assertTrue(settings.saveShared(working,loaded.buttonStyle(),loaded,shared.revision(),shared.preferences(),false));
        construction.change(construction.load().revision(),"hours",null,null,null,null,false,null,date.toString(),new ConstructionWorkspace.Hours(java.time.LocalTime.of(9,0),java.time.LocalTime.of(17,0),java.time.LocalTime.of(12,0),java.time.LocalTime.of(13,0)),null);
        Todo busy=new Todo();busy.setTaskName("音声で確認する予定");busy.setStartsAt(date.atTime(10,0));busy.setEndsAt(date.atTime(11,0));busy.setDaily(false);busy.setProgressStatus("NOT_STARTED");todos.create(busy);
        var result=voiceQueries.preview(date+"の空き時間候補");
        assertTrue(result.message().contains("保証しません"));
        @SuppressWarnings("unchecked") var slots=(List<java.util.Map<String,Object>>)result.facts().get("slots");
        for(var slot:slots){var start=java.time.LocalDateTime.parse((String)slot.get("start"));var end=java.time.LocalDateTime.parse((String)slot.get("end"));assertFalse(start.isBefore(date.atTime(11,0))&&end.isAfter(date.atTime(10,0)));assertFalse(start.isBefore(date.atTime(13,0))&&end.isAfter(date.atTime(12,0)));}
    }

    @Test void voiceAvailabilityHonorsHolidayAndVoiceSiteQueryIsOwnerScoped() {
        LocalDate date=LocalDate.now(WeatherService.TOKYO).plusDays(2);
        var loaded=settings.load();var previous=loaded.settings();
        var holidaySettings=new AppSettings(previous.progressMode(),previous.displayMode(),previous.brightnessMode(),previous.backgroundKey(),previous.companionCode(),previous.themeColor(),previous.workdayMask(),true,previous.dayOverrides());
        var shared=settings.sharedView(loaded);
        assertTrue(settings.saveShared(holidaySettings,loaded.buttonStyle(),loaded,shared.revision(),shared.preferences(),false));
        org.mockito.Mockito.when(holidayClient.getHolidays(date,date)).thenReturn(java.util.Map.of(date.toString(),"休日"));
        var holiday=voiceQueries.preview(date+"の空き時間候補");
        assertEquals(0,holiday.facts().get("total"));

        construction.change(construction.load().revision(),"site",null,"本人用音声現場","Tokyo","",false,null,null,null,null);
        var own=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        String otherUsername="qa-other-"+UUID.randomUUID().toString().substring(0,16);
        accountFixtures.update("INSERT INTO app_users (username, display_name, password_hash) VALUES (?, 'QA', '!')",otherUsername);
        long otherId=accountFixtures.queryForObject("SELECT user_id FROM app_users WHERE username = ?",Long.class,otherUsername);
        accountFixtures.update("INSERT INTO app_settings (owner_id) VALUES (?)",otherId);
        try {
            var principal=new AccountScope.Principal(otherId,otherUsername,"",true,0);
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(principal,null,java.util.List.of()));
            assertTrue(voiceQueries.preview("本人用音声現場の現場のお務め").message().contains("見つかりません"));
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(own);
        }
        assertTrue(voiceQueries.preview("本人用音声現場の現場のお務め").message().contains("0件"));
    }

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
        assertEquals(5,plan.data().version());assertFalse(plan.data().rules().isEmpty());assertFalse(plan.duplicates().isEmpty());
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
        mvc.perform(post("/api/voice-query/apply").session(session).param("token",token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedTodoId").value(t.getTodoId().toString()));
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
