package com.example.tukumo_tyou;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class Stage5RecoveryTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;

    @Test void rendersContractPagesAndPublicValidationScript() throws Exception {
        mvc.perform(get("/register")).andExpect(status().isOk())
                .andExpect(content().string(containsString("新たな契約")))
                .andExpect(content().string(containsString("UTF-8で72バイト以下")));
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(containsString("契約者の認証")));
        mvc.perform(get("/js/account-form.js")).andExpect(status().isOk());
    }

    @Test void rendersGuideAndEditableVoiceResult() throws Exception {
        var session = new org.springframework.mock.web.MockHttpSession();
        session.setAttribute("SPRING_SECURITY_CONTEXT",
                org.springframework.security.core.context.SecurityContextHolder.getContext());
        mvc.perform(get("/").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("案内役・鴉墨")))
                .andExpect(content().string(containsString("相棒を選ぶ・封印する")))
                .andExpect(content().string(containsString("修正できます")))
                .andExpect(content().string(containsString("使える音声コマンド")));
    }

    @Test void rejectsShortOverByteLimitAndMismatchedPasswords() {
        assertNotNull(accounts.register("recovery-test", "確認", "short", "short"));
        String longPassword = "あ".repeat(25);
        assertNotNull(accounts.register("recovery-test", "確認", longPassword, longPassword));
        assertNotNull(accounts.register("recovery-test", "確認", "a".repeat(12), "b".repeat(12)));
    }
}
