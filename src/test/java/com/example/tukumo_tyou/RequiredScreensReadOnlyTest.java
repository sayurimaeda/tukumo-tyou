package com.example.tukumo_tyou;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import java.util.regex.Pattern;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class RequiredScreensReadOnlyTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired TodoService todos;
    @Autowired TemplateService templates;
    @Autowired AppSettingsService appSettingsService;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void calendarNavigationKeepsItsOwnSundayBoundaryAndSectionLinks() throws Exception {
        String month = mvc.perform(get("/calendar").param("year", "2030").param("month", "2"))
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertTrue(month.contains("id=\"calendar-heading\""));
        org.junit.jupiter.api.Assertions.assertTrue(hasHref(month, "/calendar",
                Map.of("view", "week", "date", "2030-02-01"), "calendar-heading"));
        String week = mvc.perform(get("/calendar").param("view", "week").param("date", "2030-02-01"))
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertTrue(week.contains("id=\"calendar-day-2030-01-27\""));
        org.junit.jupiter.api.Assertions.assertTrue(week.contains("id=\"calendar-day-2030-02-02\""));
        org.junit.jupiter.api.Assertions.assertTrue(hasHref(week, "/todos/new",
                Map.of("calendarFocus", "2030-02-01"), null));
    }

    @Test
    void progressUpdateKeepsReviewAndReturnsToListWhenRowIsFilteredOut() throws Exception {
        Todo todo = new Todo();
        todo.setTaskName("QA progress return");
        todo.setDaily(false);
        todo.setProgressStatus("NOT_STARTED");
        todo.setScheduledDate(LocalDate.of(2030, 2, 1));
        todos.create(todo);
        var result = mvc.perform(MockMvcRequestBuilders.post("/progress/status")
                        .param("id", todo.getTodoId().toString()).param("status", "COMPLETED")
                        .param("filter", "INCOMPLETE").param("review", "month").param("anchor", "2030-02-01"))
                .andReturn();
        assertRedirect(result, "/progress", Map.of("status", "INCOMPLETE", "review", "month", "anchor", "2030-02-01"), "progress-list");
        mvc.perform(get("/progress").param("status", "INCOMPLETE").param("review", "month")
                        .param("anchor", "2030-02-01").flashAttrs(result.getFlashMap()))
                .andExpect(content().string(containsString("id=\"progress-list\"")))
                .andExpect(content().string(containsString("進捗を更新しました。")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model().attribute("reviewTotal", 1))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model().attribute("reviewPercent", 100L));
    }

    @Test
    void createShowsMultipleErrorsAndConsumesTheConfirmationTicketOnce() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/todos/confirm")
                        .param("taskName", "").param("detailMemo", "x".repeat(2001)).param("dueDate", "2030-01-09"))
                .andExpect(content().string(containsString("href=\"#taskName\"")))
                .andExpect(content().string(containsString("href=\"#detailMemo\"")))
                .andExpect(content().string(containsString("2030-01-09")));
        String name = "QA once " + UUID.randomUUID();
        var session = new org.springframework.mock.web.MockHttpSession();
        var confirmed = mvc.perform(MockMvcRequestBuilders.post("/todos/confirm").session(session)
                        .param("taskName", name).param("daily", "false"))
                .andExpect(status().isOk()).andReturn();
        String ticket = (String) confirmed.getModelAndView().getModel().get("createTicket");
        org.junit.jupiter.api.Assertions.assertNotNull(ticket);
        mvc.perform(MockMvcRequestBuilders.post("/todos").session(session)
                        .param("taskName", name).param("daily", "false").param("createTicket", ticket))
                .andExpect(redirectedUrl("/todos"));
        mvc.perform(MockMvcRequestBuilders.post("/todos").session(session)
                        .param("taskName", name).param("daily", "false").param("createTicket", ticket))
                .andExpect(status().isConflict()).andExpect(content().string(containsString(name)));
        org.junit.jupiter.api.Assertions.assertEquals(1, todos.search(name, "asc").size());
    }

    @Test
    void calendarEditReturnsToTheSelectedViewAndDay() throws Exception {
        Todo todo = new Todo();
        todo.setTaskName("QA calendar return");
        todo.setDaily(false);
        todo.setProgressStatus("NOT_STARTED");
        todos.create(todo);
        var calendarResult = mvc.perform(MockMvcRequestBuilders.post("/todos/{id}", todo.getTodoId())
                        .param("taskName", todo.getTaskName()).param("daily", "false").param("progressStatus", "COMPLETED")
                        .param("fromCalendar", "true").param("calendarView", "time-week")
                        .param("calendarFrom", "2030-01-06").param("calendarFocus", "2030-01-09"))
                .andReturn();
        assertRedirect(calendarResult, "/calendar", Map.of("view", "time-week", "date", "2030-01-06"), "calendar-day-2030-01-09");
        var listResult = mvc.perform(MockMvcRequestBuilders.post("/todos/{id}", todo.getTodoId())
                        .param("taskName", todo.getTaskName()).param("daily", "false").param("progressStatus", "COMPLETED")
                        .param("fromList", "true").param("keyword", "QA").param("status", "ALL")
                        .param("order", "desc").param("page", "2"))
                .andReturn();
        assertRedirect(listResult, "/todos", Map.of("keyword", "QA", "status", "ALL", "order", "desc",
                "page", "2", "focusTodo", todo.getTodoId().toString()), "todo-focus");
    }

    private static void assertRedirect(org.springframework.test.web.servlet.MvcResult result, String path,
                                       Map<String, String> expectedQuery, String expectedFragment) {
        URI location = URI.create(result.getResponse().getRedirectedUrl());
        org.junit.jupiter.api.Assertions.assertEquals(path, location.getPath());
        org.junit.jupiter.api.Assertions.assertEquals(expectedFragment, location.getFragment());
        org.junit.jupiter.api.Assertions.assertEquals(expectedQuery, query(location));
    }

    private static boolean hasHref(String html, String path, Map<String, String> requiredQuery, String fragment) {
        var matcher = Pattern.compile("href=\"([^\"]+)\"").matcher(html);
        while (matcher.find()) {
            try {
                URI location = URI.create(matcher.group(1).replace("&amp;", "&"));
                if (path.equals(location.getPath()) && (fragment == null || fragment.equals(location.getFragment()))
                        && query(location).entrySet().containsAll(requiredQuery.entrySet())) return true;
            } catch (IllegalArgumentException ignored) { }
        }
        return false;
    }

    private static Map<String, String> query(URI location) {
        if (location.getRawQuery() == null || location.getRawQuery().isEmpty()) return Map.of();
        return java.util.Arrays.stream(location.getRawQuery().split("&"))
                .map(part -> part.split("=", 2))
                .collect(java.util.stream.Collectors.toMap(pair -> URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        pair -> URLDecoder.decode(pair.length == 1 ? "" : pair[1], StandardCharsets.UTF_8)));
    }

    @Test
    void templateValidationKeepsItemsAndLinksToTheInvalidFields() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/templates/save").param("name", "")
                        .param("standardDays", "3661").param("items", "QA retained item").param("daily", "true"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("href=\"#template-name\"")))
                .andExpect(content().string(containsString("href=\"#template-days\"")))
                .andExpect(content().string(containsString("QA retained item")));
    }

    @Test
    @Transactional
    void voiceRegistrationPayloadPersistsThroughTheExistingApi() throws Exception {
        String name = "音声確認用-" + UUID.randomUUID();
        mvc.perform(MockMvcRequestBuilders.post("/api/todos")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"taskName\":\"" + name + "\",\"daily\":false}"))
                .andExpect(status().isCreated());
        Todo stored = todos.search(name, "asc").getFirst();
        org.junit.jupiter.api.Assertions.assertEquals(name, stored.getTaskName());
        org.junit.jupiter.api.Assertions.assertEquals(Boolean.FALSE, stored.getDaily());
        org.junit.jupiter.api.Assertions.assertEquals(appSettingsService.load().settings().initialProgress(),
                stored.getProgressStatus());
        mvc.perform(MockMvcRequestBuilders.post("/api/todos")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"taskName\":\"\",\"daily\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void homeShowsJapaneseWeekdayAndBothCalendarViewsOfferTheSameToggle() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(result -> {
            var today = (LocalDate) result.getModelAndView().getModel().get("today");
            String weekday = today.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.JAPANESE);
            String label = "%d年%d月%d日（%s）のお務めと進捗"
                    .formatted(today.getYear(), today.getMonthValue(), today.getDayOfMonth(), weekday);
            org.junit.jupiter.api.Assertions.assertTrue(result.getResponse().getContentAsString().contains(label));
        });
        for (String view : List.of("week", "month")) {
            mvc.perform(get("/calendar").param("view", view)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-view=\"" + view + "\"")))
                    .andExpect(content().string(containsString("id=\"daily-in-grid\" type=\"checkbox\"")))
                    .andExpect(content().string(containsString("毎日のお務めを暦にも表示する")));
        }
    }

    @Test
    @Transactional
    void publicPageTitlesAndMenuUseTheApprovedNames() throws Exception {
        Todo fixture = new Todo();
        fixture.setTaskName("QA title " + UUID.randomUUID());
        fixture.setDaily(false);
        fixture.setProgressStatus("NOT_STARTED");
        todos.create(fixture);
        var editId = todos.search(fixture.getTaskName(), "asc").getFirst().getTodoId();
        var pages = java.util.Map.of(
                "/", "帳場", "/todos", "お務め帖", "/todos/new", "書き入れ",
                "/todos/" + editId + "/edit", "書き直し", "/calendar", "暦",
                "/progress", "進捗帖", "/templates", "雛形帖", "/settings", "しつらえ", "/trash", "忘れ処");
        for (var page : pages.entrySet()) {
            var response = mvc.perform(get(page.getKey())).andExpect(status().isOk())
                    .andExpect(content().string(matchesPattern("(?s).*<h1\\b(?=[^>]*\\sclass=\"page-title\")[^>]*>"
                            + Pattern.quote(page.getValue()) + "</h1>.*")))
                    .andReturn().getResponse();
            org.junit.jupiter.api.Assertions.assertTrue(response.getContentAsString().contains("<title>" + page.getValue()));
        }
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(result -> {
            String html = result.getResponse().getContentAsString();
            int previous = -1;
            for (String label : List.of("帳場", "お務め帖", "暦", "進捗帖", "雛形帖", "忘れ処", "しつらえ")) {
                int current = html.indexOf("class=\"menu-label\">" + label + "</span>");
                org.junit.jupiter.api.Assertions.assertTrue(current > previous, "Menu label or order: " + label);
                previous = current;
            }
            for (String heading : List.of("本日のお務め", "本日の進捗", "お触れ")) {
                org.junit.jupiter.api.Assertions.assertTrue(html.contains(">" + heading + "</h2>"));
            }
        });
    }

    @Test
    @Transactional
    void holidayChoiceAndAllSevenWeekdaysPersistAndReloadWithoutKeepingTestChanges() throws Exception {
        var s = appSettingsService.load().settings();
        for (boolean off : List.of(true, false)) {
            mvc.perform(MockMvcRequestBuilders.post("/settings")
                    .param("progressMode", s.progressMode()).param("displayMode", s.displayMode())
                    .param("brightnessMode", s.brightnessMode())
                    .param("backgroundKey", s.backgroundKey() == null ? "" : s.backgroundKey())
                    .param("companionCode", s.companionCode() == null ? "" : s.companionCode())
                    .param("workdays", "-1", "0", "1", "2", "3", "4", "5", "6")
                    .param("holidaysOff", Boolean.toString(off)))
                    .andExpect(status().is3xxRedirection());
            assertEqualsHoliday(off);
            org.junit.jupiter.api.Assertions.assertEquals(127, appSettingsService.load().settings().workdayMask());
            mvc.perform(get("/settings")).andExpect(status().isOk());
        }
    }

    private void assertEqualsHoliday(boolean expected) {
        org.junit.jupiter.api.Assertions.assertEquals(expected, appSettingsService.load().settings().holidaysOff());
        org.junit.jupiter.api.Assertions.assertEquals(expected,
                jdbc.queryForObject("SELECT holidays_off FROM app_settings WHERE owner_id = ?", Boolean.class, AccountScope.id()));
    }

    @Test
    @Transactional
    void themeAndDisplaySettingsSaveIndependently() throws Exception {
        var original = appSettingsService.load().settings();
        for (var theme : AppSettingsService.THEMES) {
            for (String mode : List.of("SIMPLE", "YOKAI")) {
                for (String brightness : List.of("LIGHT", "DARK")) {
                    mvc.perform(MockMvcRequestBuilders.post("/settings")
                            .param("progressMode", original.progressMode()).param("displayMode", mode)
                            .param("brightnessMode", brightness).param("themeColor", theme.value())
                            .param("backgroundKey", original.backgroundKey() == null ? "" : original.backgroundKey())
                            .param("companionCode", original.companionCode() == null ? "" : original.companionCode()))
                            .andExpect(status().is3xxRedirection());
                    var saved = appSettingsService.load().settings();
                    org.junit.jupiter.api.Assertions.assertEquals(theme.value(), saved.themeColor());
                    org.junit.jupiter.api.Assertions.assertEquals(mode, saved.displayMode());
                    org.junit.jupiter.api.Assertions.assertEquals(brightness, saved.brightnessMode());
                    org.junit.jupiter.api.Assertions.assertEquals(original.backgroundKey(), saved.backgroundKey());
                    org.junit.jupiter.api.Assertions.assertEquals(original.workdayMask(), saved.workdayMask());
                    mvc.perform(get("/settings")).andExpect(status().isOk())
                            .andExpect(result -> {
                                String html = result.getResponse().getContentAsString();
                                for (String kind : List.of("simple", "yokai")) {
                                    var tag = java.util.regex.Pattern.compile(
                                            "<fieldset[^>]*class=\"[^\"]*settings-" + kind + "-background[^\"]*\"[^>]*>")
                                            .matcher(html);
                                    org.junit.jupiter.api.Assertions.assertTrue(tag.find());
                                    org.junit.jupiter.api.Assertions.assertEquals(
                                            mode.equals("SIMPLE") != kind.equals("simple"), tag.group().contains("hidden"));
                                }
                            })
                            .andExpect(content().string(containsString("name=\"themeColor\"")))
                            .andExpect(content().string(containsString("value=\"" + theme.value() + "\"")));
                }
            }
        }
        mvc.perform(MockMvcRequestBuilders.post("/settings")
                .param("progressMode", original.progressMode()).param("displayMode", "SIMPLE")
                .param("brightnessMode", "LIGHT").param("themeColor", "invalid")
                .param("backgroundKey", "").param("companionCode", ""))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    void offDayKeepsExplicitDatesAndSuppressesOnlyAutomaticRecurrence() throws Exception {
        var loaded = appSettingsService.load();
        var saved = loaded.settings();
        var request = MockMvcRequestBuilders.post("/settings")
                .param("progressMode", saved.progressMode()).param("displayMode", saved.displayMode())
                .param("brightnessMode", saved.brightnessMode())
                .param("backgroundKey", saved.backgroundKey() == null ? "" : saved.backgroundKey())
                .param("companionCode", saved.companionCode() == null ? "" : saved.companionCode())
                .param("workdays", "-1");
        mvc.perform(request).andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals(0, appSettingsService.load().settings().workdayMask());

        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Tokyo"));
        String prefix = "QA-" + UUID.randomUUID();
        for (String kind : List.of("automatic", "scheduled", "due")) {
            Todo task = new Todo();
            task.setTaskName(prefix + kind);
            task.setDaily(true);
            task.setProgressStatus(saved.initialProgress());
            if ("scheduled".equals(kind)) task.setScheduledDate(today);
            if ("due".equals(kind)) task.setDueDate(today);
            todos.create(task);
        }
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString(prefix + "automatic"))))
                .andExpect(content().string(containsString(prefix + "scheduled")))
                .andExpect(content().string(containsString(prefix + "due")));
    }
    @Test
    void implementedScreensAndExistingReadApisRenderWithoutWritingData() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/todos")).andExpect(status().isOk());
        mvc.perform(get("/todos/new")).andExpect(status().isOk());
        mvc.perform(get("/calendar")).andExpect(status().isOk()).andExpect(content().string(containsString("前の月")));
        mvc.perform(get("/calendar").param("view", "week").param("date", "2026-12-03")).andExpect(status().isOk());
        mvc.perform(get("/calendar").param("view", "week").param("date", "2027-01-01"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("2026-12-27")));
        mvc.perform(get("/progress")).andExpect(status().isOk());
        mvc.perform(get("/progress")).andExpect(content().string(containsString("href=\"/templates\"")));
        mvc.perform(get("/templates")).andExpect(status().isOk());
        mvc.perform(get("/templates/new")).andExpect(status().isOk());
        mvc.perform(get("/trash")).andExpect(status().isOk());
        mvc.perform(get("/settings")).andExpect(status().isOk());
        mvc.perform(get("/settings")).andExpect(content().string(org.hamcrest.Matchers.not(containsString("保存済みの背景"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("選択中の背景"))));
        mvc.perform(get("/api/todos")).andExpect(status().isOk());
        mvc.perform(get("/api/holidays").param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk());
    }

    @Test
    @Transactional
    void calendarApiIncludesScheduledDateOnlyAndDailyTodos() throws Exception {
        String scheduledName = "QA-SCHEDULED-" + UUID.randomUUID();
        Todo scheduled = new Todo(); scheduled.setTaskName(scheduledName); scheduled.setScheduledDate(LocalDate.of(2026, 12, 16));
        scheduled.setDaily(false); scheduled.setProgressStatus("NOT_STARTED"); todos.create(scheduled);
        String dailyName = "QA-DAILY-" + UUID.randomUUID();
        Todo daily = new Todo(); daily.setTaskName(dailyName); daily.setDaily(true); daily.setProgressStatus("NOT_STARTED"); todos.create(daily);

        mvc.perform(get("/api/todos").param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk()).andExpect(content().string(containsString(scheduledName)))
                .andExpect(content().string(containsString(dailyName)));
    }

    @Test
    @Transactional
    void settingsSaveReflectsWithoutPersistingTheTestChange() throws Exception {
        AppSettingsService.Loaded loaded = appSettingsService.load();
        org.junit.jupiter.api.Assertions.assertTrue(loaded.available());
        String nextProgress = loaded.settings().isTwoStep() ? "THREE_STEP" : "TWO_STEP";
        AppSettings original = loaded.settings();
        AppSettings expected = new AppSettings(nextProgress,
                "SIMPLE".equals(original.displayMode()) ? "YOKAI" : "SIMPLE",
                "LIGHT".equals(original.brightnessMode()) ? "DARK" : "LIGHT",
                "moon-blue".equals(original.backgroundKey()) ? "mist-purple" : "moon-blue",
                "kappa".equals(original.companionCode()) ? "bake-tanuki" : "kappa", original.themeColor(), original.workdayMask());
        ButtonStyle style = loaded.canSaveButtonStyle()
                ? (loaded.buttonStyle() == ButtonStyle.STONE ? ButtonStyle.OFUDA : ButtonStyle.STONE)
                : loaded.buttonStyle();
        mvc.perform(MockMvcRequestBuilders.post("/settings")
                .param("progressMode", expected.progressMode()).param("displayMode", expected.displayMode())
                .param("brightnessMode", expected.brightnessMode()).param("backgroundKey", expected.backgroundKey())
                .param("companionCode", expected.companionCode()).param("buttonStyle", style.name()))
                .andExpect(status().is3xxRedirection());
        AppSettingsService.Loaded saved = appSettingsService.load();
        org.junit.jupiter.api.Assertions.assertEquals(expected, saved.settings());
        org.junit.jupiter.api.Assertions.assertEquals(style, saved.buttonStyle());
    }

    @Test
    @Transactional
    void progressTrashAndTemplateFlowsWorkAndRollbackTestRows() throws Exception {
        String name = "QA-" + UUID.randomUUID();
        var session = new org.springframework.mock.web.MockHttpSession();
        var confirmation = mvc.perform(MockMvcRequestBuilders.post("/todos/confirm").session(session).param("taskName", name)
                .param("dueDate", "").param("daily", "false"))
                .andExpect(status().isOk()).andExpect(content().string(containsString(name))).andReturn();
        String createTicket = (String) confirmation.getModelAndView().getModel().get("createTicket");
        org.junit.jupiter.api.Assertions.assertNotNull(createTicket);
        mvc.perform(MockMvcRequestBuilders.post("/todos").session(session).param("taskName", name)
                .param("dueDate", "").param("daily", "false").param("createTicket", createTicket))
                .andExpect(status().is3xxRedirection());
        Todo todo = todos.search(name, "asc").stream().filter(t -> t.getTaskName().equals(name)).findFirst().orElseThrow();
        mvc.perform(get("/todos").param("keyword", name).param("order", "asc"))
                .andExpect(status().isOk()).andExpect(content().string(containsString(name)));
        mvc.perform(get("/todos/{id}/edit", todo.getTodoId())).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.post("/todos/{id}/confirm", todo.getTodoId())
                .param("taskName", name + " edited").param("scheduledDate", "")
                .param("dueDate", "").param("daily", "false").param("progressStatus", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(content().string(containsString(name + " edited")));
        mvc.perform(MockMvcRequestBuilders.post("/todos/{id}", todo.getTodoId())
                .param("taskName", name + " edited").param("daily", "false").param("progressStatus", "COMPLETED"))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals(name + " edited", todos.findById(todo.getTodoId()).getTaskName());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/progress/status")
                .param("id", todo.getTodoId().toString()).param("status", "COMPLETED"))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals("COMPLETED", todos.findById(todo.getTodoId()).getProgressStatus());
        mvc.perform(get("/progress").param("status", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(content().string(containsString(name + " edited")));

        mvc.perform(get("/todos/{id}/delete", todo.getTodoId())).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.post("/todos/{id}/delete", todo.getTodoId()).param("keyword", "").param("order", "asc"))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertTrue(todos.findTrash().stream().anyMatch(t -> todo.getTodoId().equals(t.getTodoId())));
        mvc.perform(get("/trash/{id}", todo.getTodoId())).andExpect(status().isOk());
        mvc.perform(get("/trash/{id}/edit", todo.getTodoId())).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/trash/{id}/confirm", todo.getTodoId())
                .param("taskName", name + " edited").param("progressStatus", "NOT_STARTED").param("daily", "false"))
                .andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/trash/{id}/save", todo.getTodoId())
                .param("taskName", name + " edited").param("progressStatus", "NOT_STARTED").param("daily", "false"))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertTrue(todos.findTrash().stream().anyMatch(t -> todo.getTodoId().equals(t.getTodoId()) && (name + " edited").equals(t.getTaskName())));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/trash/{id}/restore", todo.getTodoId()))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertNotNull(todos.findById(todo.getTodoId()));

        todos.delete(todo.getTodoId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/trash/{id}/delete", todo.getTodoId()))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertTrue(todos.findTrash().stream().noneMatch(t -> todo.getTodoId().equals(t.getTodoId())));

        mvc.perform(MockMvcRequestBuilders.post("/templates/save").param("name", name)
                .param("items", name + " item").param("daily", "false"))
                .andExpect(redirectedUrl("/templates#template-list"));
        TodoTemplate template = templates.findAll().stream().filter(t -> t.getTemplateName().equals(name)).findFirst().orElseThrow();
        mvc.perform(get("/templates/{id}/edit", template.getTemplateId())).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.post("/templates/save").param("id", template.getTemplateId().toString())
                .param("name", name + " updated").param("items", name + " item").param("daily", "false"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(MockMvcRequestBuilders.post("/templates/{id}/add", template.getTemplateId()))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertTrue(todos.search(name + " item", "asc").size() == 1);
        mvc.perform(MockMvcRequestBuilders.post("/templates/{id}/delete", template.getTemplateId()))
                .andExpect(redirectedUrl("/templates#template-list"));
        org.junit.jupiter.api.Assertions.assertTrue(templates.findAll().stream().noneMatch(t -> template.getTemplateId().equals(t.getTemplateId())));
    }
}
