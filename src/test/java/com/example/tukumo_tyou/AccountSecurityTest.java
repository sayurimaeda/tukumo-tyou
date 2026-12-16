package com.example.tukumo_tyou;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountSecurityTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AccountService accounts;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    private final String password = UUID.randomUUID().toString();

    @Test
    void protectsListsAndDirectIdsAndSharesOnlyWithinTheSameAccount() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/api/todos.csv")).andExpect(status().isUnauthorized());
        String userA = register();
        String userB = register();
        MockHttpSession a = login(userA, false).session();
        MockHttpSession secondA = login(userA, false).session();
        MockHttpSession b = login(userB, false).session();
        mvc.perform(post("/api/todos").session(a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"taskName\":\"秘密A\"}")).andExpect(status().isForbidden());
        var create = mvc.perform(post("/api/todos").session(a).header("X-CSRF-TOKEN", token("/settings", a))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"taskName\":\"秘密A\",\"daily\":true}"))
                .andExpect(status().isCreated()).andReturn();
        String todoUri = create.getResponse().getHeader("Location");
        String todoId = todoUri.substring(todoUri.lastIndexOf('/') + 1);
        mvc.perform(get(todoUri).session(secondA)).andExpect(jsonPath("$.taskName").value("秘密A"));
        mvc.perform(get(todoUri).session(b)).andExpect(status().isNotFound());
        mvc.perform(delete(todoUri).session(b).header("X-CSRF-TOKEN", token("/settings", b)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/todos/{id}/pin", todoId).session(b).header("X-CSRF-TOKEN", token("/settings", b))
                        .param("pinned", "true")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/todos").session(a)).andExpect(content().string(not(containsString("is-pinned"))));
        mvc.perform(get("/api/todos.csv").session(secondA)).andExpect(content().string(containsString("秘密A")));
        mvc.perform(get("/api/todos.csv").session(b)).andExpect(content().string(not(containsString("秘密A"))));
        mvc.perform(get("/api/todos").session(b)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void remembersRevokesAndRejectsDuplicateRegistrationAndBadPasswords() throws Exception {
        String username = register();
        MockHttpSession registration = new MockHttpSession();
        mvc.perform(post("/register").session(registration).param("_csrf", token("/register", registration))
                        .param("username", username.toUpperCase(java.util.Locale.ROOT)).param("displayName", "QA")
                        .param("password", password).param("confirmation", password))
                .andExpect(content().string(containsString("このログインIDは使用できません。")));
        MockHttpSession invalid = new MockHttpSession();
        mvc.perform(post("/login").session(invalid).param("_csrf", token("/login", invalid))
                        .param("username", username).param("password", "invalid"))
                .andExpect(redirectedUrl("/login?error"));
        var login = login(username, true);
        assertNotNull(login.cookie());
        assertTrue(login.cookie().isHttpOnly());
        assertEquals("Lax", login.cookie().getAttribute("SameSite"));
        var resumed = mvc.perform(get("/api/todos").cookie(login.cookie())).andExpect(status().isOk()).andReturn();
        Cookie rotated = resumed.getResponse().getCookie("remember-me");
        assertNotNull(rotated);
        jdbc.update("UPDATE app_users SET enabled = FALSE WHERE username = ?", username);
        mvc.perform(get("/api/todos").session(login.session())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/todos").cookie(rotated)).andExpect(status().isUnauthorized());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM persistent_logins WHERE username = ?", Integer.class, username));
    }

    @Test
    void expiresRememberedLoginAndLogoutInvalidatesTheToken() throws Exception {
        String username = register();
        var first = login(username, true);
        jdbc.update("UPDATE persistent_logins SET last_used = CURRENT_TIMESTAMP - INTERVAL 31 DAY WHERE username = ?", username);
        mvc.perform(get("/api/todos").cookie(first.cookie())).andExpect(status().isUnauthorized());
        var second = login(username, true);
        mvc.perform(post("/logout").session(second.session()).cookie(second.cookie())
                        .param("_csrf", token("/settings", second.session())))
                .andExpect(redirectedUrl("/login?logout"));
        assertTrue(second.session().isInvalid());
        mvc.perform(get("/api/todos").cookie(second.cookie())).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeConfirmsCurrentPasswordAndInvalidatesThisSession() throws Exception {
        String username=register();
        var login=login(username,false);
        mvc.perform(post("/account/password").session(login.session())
                        .param("_csrf",token("/settings",login.session()))
                        .param("currentPassword",password).param("newPassword","new-secure-pass-123")
                        .param("confirmation","new-secure-pass-123"))
                .andExpect(redirectedUrl("/login"));
        assertTrue(login.session().isInvalid());
        var rejectedSession=new MockHttpSession();
        mvc.perform(post("/login").session(rejectedSession).param("username",username).param("password",password)
                        .param("_csrf",token("/login",rejectedSession)))
                .andExpect(redirectedUrl("/login?error"));
        var acceptedSession=new MockHttpSession();
        mvc.perform(post("/login").session(acceptedSession).param("username",username).param("password","new-secure-pass-123")
                        .param("_csrf",token("/login",acceptedSession)))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void registrationAndLoginPresentSeparateFieldsInOrder() throws Exception {
        String page = mvc.perform(get("/register")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        int index = -1;
        for (String field : java.util.List.of("username", "affiliation", "displayName", "password", "confirmation")) {
            int next = page.indexOf("id=\"" + field + "\"");
            assertTrue(next > index, field);
            String input = page.substring(next, page.indexOf('>', next));
            assertEquals(!field.equals("affiliation"), input.contains("required"));
            index = next;
        }
        assertTrue(page.contains("帳面に名を記す") && page.contains("契約者名（所属）") && page.contains("任意"));
        mvc.perform(get("/login")).andExpect(content().string(containsString(">ログインID</label>")))
                .andExpect(content().string(not(containsString("契約者名"))))
                .andExpect(content().string(not(containsString("name=\"displayName\""))))
                .andExpect(content().string(not(containsString("name=\"affiliation\""))));
    }

    @Test
    void employeeNumbersKeepLeadingZerosAndAllowSharedJapaneseNames() throws Exception {
        String digits = Long.toString(java.util.concurrent.ThreadLocalRandom.current().nextLong(10000000, 99999999));
        String company = "つくも建設　工事部";
        for (String id : java.util.List.of("00" + digits, digits)) {
            var session = new MockHttpSession();
            mvc.perform(post("/register").session(session).param("_csrf", token("/register", session))
                    .param("username", id).param("affiliation", company).param("displayName", "あおい")
                    .param("password", password).param("confirmation", password))
                    .andExpect(redirectedUrl("/login?registered"));
            assertEquals(id, accounts.loadUserByUsername(id).username());
            mvc.perform(get("/settings").session(login(id, false).session()))
                    .andExpect(content().string(containsString(company)))
                    .andExpect(content().string(containsString("value=\"あおい\"")));
        }
        assertNotEquals(accounts.loadUserByUsername(digits).id(), accounts.loadUserByUsername("00" + digits).id());
        assertNotNull(accounts.register(digits, "別会社", "別名", password, password));
    }

    @Test
    void personalIdIsCaseInsensitiveAndOptionalAffiliationIsNull() throws Exception {
        String id = "My_ID." + UUID.randomUUID().toString().substring(0, 12);
        assertNull(accounts.register(id, "　 ", "個人", password, password));
        String canonical = id.toLowerCase(java.util.Locale.ROOT);
        assertNull(jdbc.queryForObject("SELECT affiliation FROM app_users WHERE username=?", String.class, canonical));
        assertNotNull(accounts.register(canonical, "別会社", "個人", password, password));
        mvc.perform(get("/").session(login(id, false).session()))
                .andExpect(content().string(containsString("id=\"account-display-name\">個人</span>")));
        for (String invalid : java.util.List.of("　", "改\n行", "あ".repeat(61))) {
            assertNotNull(accounts.register("other-id", "", invalid, password, password));
        }
        assertNotNull(accounts.register("other-id", "社".repeat(121), "個人", password, password));
    }

    @Test
    void legacyProfileChangePreservesOwnershipAndRememberedSessions() throws Exception {
        String id = "qa-" + UUID.randomUUID().toString().substring(0, 20);
        jdbc.update("INSERT INTO app_users(username,display_name,password_hash) VALUES (?,?,?)",
                id, "昔の呼び名", encoder.encode(password));
        var original = accounts.loadUserByUsername(id);
        long owner = original.id();
        jdbc.update("INSERT INTO app_settings(owner_id,companion_code) VALUES (?,'kappa')", owner);
        jdbc.update("INSERT INTO todos(owner_id,task_name,progress_status) VALUES (?,'本人のお務め','NOT_STARTED')", owner);
        jdbc.update("INSERT INTO todo_templates(owner_id,template_name) VALUES (?,'本人の雛形')", owner);
        jdbc.update("""
                INSERT INTO construction_workspace(owner_id,document_json,revision)
                VALUES (?, '{"sites":[{"id":"a","name":"既存現場","region":"","memo":"","archived":false}],
                "assignments":{},"hours":{},"notes":{"2026-12-15":{"handover":"日報","addition":"追記"}}}',1)
                """, owner);
        String saved = jdbc.queryForObject("SELECT document_json FROM construction_workspace WHERE owner_id=?", String.class, owner);
        var first = login(id, true);
        var second = login(id, false).session();
        assertEquals(30 * 86400, first.cookie().getMaxAge());
        mvc.perform(get("/settings").session(first.session())).andExpect(content().string(containsString("昔の呼び名")));
        String other = "qa-" + UUID.randomUUID().toString().substring(0, 20);
        assertNull(accounts.register(other, "開発部", "星", password, password));
        long foreign = accounts.loadUserByUsername(other).id();
        mvc.perform(post("/account/profile").session(first.session())
                        .param("_csrf", token("/settings", first.session())).param("currentPassword", password)
                        .param("userId", Long.toString(foreign)).param("username", other)
                        .param("affiliation", "開発部").param("displayName", "星"))
                .andExpect(redirectedUrl("/settings#profile-title")).andExpect(flash().attributeExists("settingsMessage"));
        assertTrue(original.equals(accounts.loadUserByUsername(id)));
        mvc.perform(get("/").session(second)).andExpect(content().string(containsString("星さん、今日もよろしくお願いします。")));
        mvc.perform(get("/settings").cookie(first.cookie())).andExpect(status().isOk())
                .andExpect(content().string(containsString("開発部")));
        mvc.perform(get("/api/todos").session(second)).andExpect(jsonPath("$[0].taskName").value("本人のお務め"));
        mvc.perform(get("/api/todos").session(login(other, false).session())).andExpect(jsonPath("$.length()").value(0));
        assertEquals("本人の雛形", jdbc.queryForObject("SELECT template_name FROM todo_templates WHERE owner_id=?", String.class, owner));
        assertEquals(saved, jdbc.queryForObject("SELECT document_json FROM construction_workspace WHERE owner_id=?", String.class, owner));
        mvc.perform(post("/account/profile").session(second).param("_csrf", token("/settings", second))
                        .param("userId", Long.toString(foreign)).param("currentPassword", password)
                        .param("affiliation", "").param("displayName", "空"))
                .andExpect(flash().attributeExists("settingsMessage"));
        assertNull(jdbc.queryForObject("SELECT affiliation FROM app_users WHERE user_id=?", String.class, owner));
        assertEquals("星", jdbc.queryForObject("SELECT display_name FROM app_users WHERE user_id=?", String.class, foreign));
        assertEquals("開発部", jdbc.queryForObject("SELECT affiliation FROM app_users WHERE user_id=?", String.class, foreign));
    }

    @Test
    void profileRequiresCsrfValidNamesAndPasswordAndRespectsPasswordRevocation() throws Exception {
        String id = "qa-" + UUID.randomUUID().toString().substring(0, 20);
        assertNull(accounts.register(id, "", "元の名前", password, password));
        var first = login(id, true);
        var session = login(id, false).session();
        mvc.perform(post("/account/profile").session(session)).andExpect(status().isForbidden());
        for (String[] input : new String[][]{{"部署","名前","incorrect"},{"部署"," ",password},
                {"あ".repeat(121),"名前",password},{"部署","あ".repeat(61),password},{"改\n行","名前",password}}) {
            mvc.perform(post("/account/profile").session(session).param("_csrf",token("/settings",session))
                    .param("affiliation",input[0]).param("displayName",input[1]).param("currentPassword",input[2]))
                    .andExpect(flash().attributeExists("settingsError"));
        }
        assertEquals("元の名前", jdbc.queryForObject("SELECT display_name FROM app_users WHERE username=?", String.class, id));
        String replacement = UUID.randomUUID().toString();
        mvc.perform(post("/account/password").session(session).param("_csrf",token("/settings",session))
                .param("currentPassword",password).param("newPassword",replacement).param("confirmation",replacement))
                .andExpect(redirectedUrl("/login"));
        mvc.perform(get("/api/todos").session(first.session())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/todos").cookie(first.cookie())).andExpect(status().isUnauthorized());
    }

    private String uniqueId() {
        return "qa-" + UUID.randomUUID().toString().substring(0, 20);
    }

    @Test
    void acceptsEightNineAndTenCharactersWithoutCompositionRules() throws Exception {
        for (String value : java.util.List.of("morningx", "684295107", "花の小道をたどる朝日")) {
            String id = uniqueId();
            assertNull(accounts.register(id, "利用者", value, value));
            assertTrue(encoder.matches(value, accounts.loadUserByUsername(id).hash()));
            var login = login(id, true, value);
            assertEquals(30 * 86400, login.cookie().getMaxAge());
            mvc.perform(get("/api/todos").cookie(login.cookie())).andExpect(status().isOk());
        }
    }

    @Test
    void rejectsShortPasswordsAndCountsUnicodeCodePoints() {
        String id = uniqueId();
        for (int n = 0; n <= 7; n++) {
            String value = "abcdefg".substring(0, n);
            assertTrue(accounts.register(id, "利用者", value, value).contains("あと" + (8 - n) + "文字"));
        }
        String seven = "春夏秋冬の空🌙";
        assertTrue(accounts.register(id, "利用者", seven, seven).contains("あと1文字"));
        String eight = seven + "星";
        assertTrue(accounts.register(id, "利用者", eight, eight + "違").contains("一致しません"));
        assertNull(accounts.register(id, "利用者", eight, eight));
    }

    @Test
    void rejectsCommonSequencesRepetitionsAndLoginIdBeforeInsert() {
        String id = uniqueId();
        for (String value : java.util.List.of("12345678", "1234567890", "password", "Password123",
                "abcdefgh", "aaaaaaaa", "１２３４５６７８", "🌙".repeat(8), "工事工事工事工事",
                "abcdabcd", "87654321", "qwertyuiop", "Welcome2026!", "  ", id, id.toUpperCase(java.util.Locale.ROOT))) {
            assertNotNull(accounts.register(id, "利用者", value, value));
        }
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username=?", Integer.class, id));
        assertNull(PasswordPolicy.validate(id, "sunshinefield", "sunshinefield"));
    }

    @Test
    void acceptsExactlySeventyTwoBytesButNeverAuthenticatesAnOverlongPrefix() throws Exception {
        String id = uniqueId();
        String boundary = "青い空と白い雲と".repeat(3);
        assertEquals(72, boundary.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
        String over = boundary + "x";
        assertNotNull(accounts.register(id, "利用者", over, over));
        assertNotNull(accounts.register(id, "利用者", boundary, over));
        assertNull(accounts.register(id, "利用者", boundary, boundary));
        var principal = accounts.loadUserByUsername(id);
        assertFalse(encoder.matches(over, principal.hash()));
        assertNotNull(accounts.changePassword(principal.id(), over, password, password));
        assertNotNull(accounts.changePassword(principal.id(), boundary, over, over));
        var invalid = new MockHttpSession();
        mvc.perform(post("/login").session(invalid).param("_csrf", token("/login", invalid))
                .param("username", id).param("password", over)).andExpect(redirectedUrl("/login?error"));
        login(id, false, boundary);
    }

    @Test
    void legacySecretStillWorksUntilOwnerChoosesAnEightCharacterReplacement() throws Exception {
        String id = uniqueId();
        String previous = "password123456";
        jdbc.update("INSERT INTO app_users(username,display_name,password_hash) VALUES (?,?,?)",
                id, "既存利用者", encoder.encode(previous));
        var original = accounts.loadUserByUsername(id);
        jdbc.update("INSERT INTO app_settings(owner_id) VALUES (?)", original.id());
        var one = login(id, true, previous);
        var two = login(id, false, previous);
        mvc.perform(get("/settings").session(one.session()))
                .andExpect(content().string(containsString("8文字以上で入力してください")))
                .andExpect(content().string(containsString("10文字以上をおすすめします")))
                .andExpect(content().string(containsString("id=\"new-confirmation\"")));
        String next = "七色の雲を眺める";
        for (String[] pair : new String[][]{{"little", "little"}, {id, id}, {"password", "password"}, {next, next + "x"}}) {
            mvc.perform(post("/account/password").session(one.session()).param("_csrf", token("/settings", one.session()))
                            .param("currentPassword", previous).param("newPassword", pair[0]).param("confirmation", pair[1]))
                    .andExpect(redirectedUrl("/settings")).andExpect(flash().attributeExists("settingsError"));
        }
        assertTrue(original.equals(accounts.loadUserByUsername(id)));
        mvc.perform(post("/account/password").session(one.session()).param("_csrf", token("/settings", one.session()))
                        .param("currentPassword", previous).param("newPassword", next).param("confirmation", next))
                .andExpect(redirectedUrl("/login"));
        assertTrue(one.session().isInvalid());
        mvc.perform(get("/api/todos").session(two.session())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/todos").cookie(one.cookie())).andExpect(status().isUnauthorized());
        login(id, false, next);
    }

    @Test
    void loginRateLimitAppliesAcrossCaseVariantsInMockRequests() throws Exception {
        String id = uniqueId();
        var session = new MockHttpSession();
        String csrf = token("/login", session);
        for (int i = 0; i <= 10; i++) {
            var request = post("/login").servletPath("/login").session(session)
                    .with(r -> { r.setRemoteAddr("192.0.2.42"); return r; })
                    .param("_csrf", csrf).param("username", i % 2 == 0 ? id : id.toUpperCase(java.util.Locale.ROOT))
                    .param("password", "mock-invalid");
            if (i < 10) mvc.perform(request).andExpect(redirectedUrl("/login?error"));
            else mvc.perform(request).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "600"));
        }
    }

    @Test
    void registerValidatesEvenWithoutJavascriptAndSeparatesShortPasswordAccounts() throws Exception {
        String id = uniqueId();
        var session = new MockHttpSession();
        String csrf = token("/register", session);
        for (String value : java.util.List.of("password", "hiraganx")) {
            var result = mvc.perform(post("/register").session(session).param("_csrf", csrf)
                    .param("username", id).param("displayName", "本人").param("affiliation","工事部")
                    .param("password", value).param("confirmation", value));
            if (value.equals("password")) result.andExpect(content().string(containsString("推測されやすい合言葉です")));
            else result.andExpect(redirectedUrl("/login?registered"));
        }
        String other = uniqueId();
        assertNull(accounts.register(other, "工事部", "本人", "hiraganx", "hiraganx"));
        jdbc.update("INSERT INTO todos(owner_id,task_name,progress_status) VALUES (?,'本人用','NOT_STARTED')",
                accounts.loadUserByUsername(id).id());
        mvc.perform(get("/api/todos").session(login(id, false, "hiraganx").session())).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/todos").session(login(other, false, "hiraganx").session())).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void deletionRequiresConfirmationCsrfAndCurrentPassword() throws Exception {
        String id = uniqueId();
        assertNull(accounts.register(id, "削除確認", password, password));
        var session = login(id, false).session();
        mvc.perform(get("/settings").session(session)).andExpect(content().string(containsString("危険な操作")))
                .andExpect(content().string(containsString("ログアウト")))
                .andExpect(content().string(containsString("href=\"/account/delete\"")));
        mvc.perform(post("/account/delete").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/account/delete").session(session).param("_csrf", token("/settings", session))
                .param("currentPassword", password).param("acknowledge", "delete")).andExpect(redirectedUrl("/settings"));
        for (boolean acknowledge : new boolean[]{false, true}) {
            String csrf = token("/account/delete", session);
            String ticket = (String) session.getAttribute("deleteTicket");
            assertNotNull(ticket);
            mvc.perform(post("/account/delete").session(session).param("_csrf", csrf).param("ticket", ticket)
                    .param("acknowledge", acknowledge ? "delete" : "")
                    .param("currentPassword", acknowledge ? UUID.randomUUID().toString() : password))
                    .andExpect(redirectedUrl(acknowledge ? "/account/delete" : "/settings"));
            assertNull(session.getAttribute("deleteTicket"));
            assertTrue(accounts.isCurrent(accounts.loadUserByUsername(id)));
        }
    }

    @Test
    void deletionRemovesOnlyTheAuthenticatedLedgerAndRevokesEverySession() throws Exception {
        String id = uniqueId(), other = uniqueId();
        assertNull(accounts.register(id, "同じ呼び名", password, password));
        assertNull(accounts.register(other, "同じ呼び名", password, password));
        long owner = accounts.loadUserByUsername(id).id(), kept = accounts.loadUserByUsername(other).id();
        for (long user : new long[]{owner, kept}) {
            jdbc.update("INSERT INTO user_genres(owner_id,genre_id,name) VALUES (?,UUID(),'分類')",user);
            jdbc.update("INSERT INTO todos(owner_id,task_name,progress_status) VALUES (?,'確認','NOT_STARTED')", user);
            jdbc.update("INSERT INTO todo_templates(owner_id,template_name) VALUES (?,'確認')", user);
            jdbc.update("INSERT INTO todo_template_items(template_id,task_name) SELECT template_id,'確認' FROM todo_templates WHERE owner_id=?", user);
            jdbc.update("INSERT INTO construction_workspace(owner_id,document_json,revision) VALUES (?,'{}',1)", user);
            jdbc.update("INSERT INTO workday_override VALUES (?,CURRENT_DATE(),true)", user);
            jdbc.update("INSERT INTO account_restore_receipt VALUES (?,REPEAT('a',64),NOW())", user);
            jdbc.update("INSERT INTO notice_history(owner_id,notice_date,kind,occurred_at) VALUES (?,CURRENT_DATE(),'MORNING',NOW())", user);
        }
        var first = login(id, true);
        var second = login(id, true);
        var retained = login(other, true);
        String csrf = token("/account/delete", first.session());
        mvc.perform(post("/account/delete").session(first.session()).param("_csrf", csrf)
                .param("ticket", (String) first.session().getAttribute("deleteTicket"))
                .param("owner_id", Long.toString(kept)).param("acknowledge", "delete").param("currentPassword", password))
                .andExpect(redirectedUrl("/login?deleted")).andExpect(cookie().maxAge("remember-me", 0))
                .andExpect(cookie().maxAge("JSESSIONID", 0));
        assertTrue(first.session().isInvalid());
        for (String table : new String[]{"app_settings","todos","todo_templates","notice_history","construction_workspace",
                "workday_override","account_restore_receipt","user_genres"}) {
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE owner_id=?", Integer.class, owner));
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE owner_id=?", Integer.class, kept));
        }
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM persistent_logins WHERE username=?", Integer.class, id));
        mvc.perform(get("/api/todos").session(second.session())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/todos").cookie(second.cookie())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/todos").session(retained.session())).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/todos").cookie(retained.cookie())).andExpect(status().isOk());
    }

    private String register() throws Exception {
        String name = "qa-" + UUID.randomUUID().toString().substring(0, 24);
        var session = new MockHttpSession();
        mvc.perform(post("/register").session(session).param("_csrf", token("/register", session))
                        .param("username", name).param("displayName", "QA")
                        .param("password", password).param("confirmation", password))
                .andExpect(redirectedUrl("/login?registered"));
        assertNotEquals(password, jdbc.queryForObject("SELECT password_hash FROM app_users WHERE username = ?", String.class, name));
        return name;
    }

    private String token(String path, MockHttpSession session) throws Exception {
        MvcResult page = mvc.perform(get(path).session(session)).andExpect(status().isOk()).andReturn();
        return ((CsrfToken) page.getRequest().getAttribute(CsrfToken.class.getName())).getToken();
    }

    private Login login(String username, boolean remember) throws Exception {
        return login(username, remember, password);
    }

    private Login login(String username, boolean remember, String password) throws Exception {
        var session = new MockHttpSession();
        String id = session.getId();
        var form = post("/login").session(session).with(request -> {
                    request.setRequestedSessionId(id);
                    request.setRequestedSessionIdValid(true);
                    return request;
                }).param("_csrf", token("/login", session))
                .param("username", username).param("password", password);
        if (remember) form.param("remember-me", "on");
        var result = mvc.perform(form).andExpect(redirectedUrl("/")).andReturn();
        var authenticated = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(authenticated);
        assertNotEquals(id, authenticated.getId());
        return new Login(authenticated, result.getResponse().getCookie("remember-me"));
    }

    private record Login(MockHttpSession session, Cookie cookie) {}
}
