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
                .andExpect(content().string(containsString("この利用者名は使用できません。")));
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
