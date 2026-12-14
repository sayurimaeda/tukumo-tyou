package com.example.tukumo_tyou;

import java.util.List;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Transactional
class CompanionSettingsTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired AppSettingsService settings;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.mybatis.spring.SqlSessionTemplate sql;

    private void save(String code, int expectedStatus) throws Exception {
        var s=settings.load().settings();
        mvc.perform(post("/settings").param("progressMode",s.progressMode()).param("displayMode",s.displayMode())
                .param("brightnessMode",s.brightnessMode()).param("backgroundKey",s.backgroundKey()==null?"":s.backgroundKey())
                .param("themeColor",s.themeColor()==null?"":s.themeColor()).param("holidaysOff",Boolean.toString(s.holidaysOff()))
                .param("companionCode",code))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void voiceHeadingFollowsTheCompanionChoiceWithTheSameControls() throws Exception {
        for (String companion : List.of("kappa", "sealed", "")) {
            save(companion, 302);
            String heading = "kappa".equals(companion) ? "お務め指示" : "声のおつとめ";
            mvc.perform(get("/")).andExpect(status().isOk())
                    .andExpect(content().string(containsString("id=\"voice-title\">" + heading + "</h2>")))
                    .andExpect(content().string(containsString("id=\"voice-start\"")))
                    .andExpect(content().string(containsString("id=\"read-progress\"")))
                    .andExpect(content().string(containsString("data-speech-text=\"本日のお務めは")))
                    .andExpect(content().string(containsString("id=\"stop-reading\"")));
        }
    }

    @Test
    void allFourPersistReloadAndRenderTheirStillImagesWithoutChangingOtherSettings() throws Exception {
        var original=settings.load().settings();
        long todos=jdbc.queryForObject("SELECT COUNT(*) FROM todos",Long.class);
        for(var c:Companion.OPTIONS){
            save(c.id(),302);
            assertEquals(c.id(),settings.load().settings().companionCode());
            assertEquals(c.id(),jdbc.queryForObject("SELECT companion_code FROM app_settings WHERE owner_id=?",String.class,AccountScope.id()));
            assertEquals(original.backgroundKey(),settings.load().settings().backgroundKey());
            assertEquals(original.workdayMask(),settings.load().settings().workdayMask());
            assertEquals(original.holidaysOff(),settings.load().settings().holidaysOff());
            mvc.perform(get("/settings")).andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-companion-choice=\""+c.id()+"\"")));
            mvc.perform(get("/")).andExpect(status().isOk())
                    .andExpect(content().string(containsString(c.imageUrl())))
                    .andExpect(content().string(containsString(c.label())))
                    .andExpect(content().string(not(containsString("キャラクターは選定待ちです"))));
        }
        assertEquals(todos,jdbc.queryForObject("SELECT COUNT(*) FROM todos",Long.class));
    }

    @Test
    void legacyChoiceIsNeverMappedAndNewGuideOrInventedValuesAreRejected() throws Exception {
        for(String legacy:List.of("A","B","C")){
            jdbc.update("UPDATE app_settings SET companion_code=? WHERE owner_id=?",legacy,AccountScope.id());
            sql.clearCache();
            mvc.perform(get("/settings")).andExpect(status().isOk())
                    .andExpect(content().string(containsString("選び直して保存")))
                    .andExpect(content().string(not(containsString("妖怪"+legacy))));
            mvc.perform(get("/")).andExpect(status().isOk())
                    .andExpect(content().string(containsString("相棒を選び直してください")))
                    .andExpect(content().string(not(containsString("妖怪"+legacy))));
            save(legacy,302);
            assertEquals(legacy,settings.load().settings().companionCode());
        }
        save("kappa",302);
        save("karasumi",400);
        save("invented-yokai",400);
        save("A",400);
        assertEquals("kappa",settings.load().settings().companionCode());
    }

    @Test
    void sealedChoiceUsesExistingColumnAndHidesTheHomeCardUntilReselected() throws Exception {
        String sealedImage = "/images/companions/sealed/companion-sealed-scroll-512-with-seal.png";
        var original=settings.load().settings();
        long todos=jdbc.queryForObject("SELECT COUNT(*) FROM todos",Long.class);
        save(AppSettingsService.SEALED_COMPANION_CODE,302);
        assertEquals(AppSettingsService.SEALED_COMPANION_CODE,settings.load().settings().companionCode());
        assertEquals(AppSettingsService.SEALED_COMPANION_CODE,
                jdbc.queryForObject("SELECT companion_code FROM app_settings WHERE owner_id=?",String.class,AccountScope.id()));
        assertEquals(original.backgroundKey(),settings.load().settings().backgroundKey());
        assertEquals(original.themeColor(),settings.load().settings().themeColor());
        mvc.perform(get("/settings")).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-companion-choice=\"sealed\"")))
                .andExpect(content().string(containsString(sealedImage)))
                .andExpect(content().string(containsString("aria-pressed=\"true\"")))
                .andExpect(content().string(not(containsString("<select name=\"companionCode\""))))
                .andExpect(content().string(not(containsString("<select id=\"backgroundKey\""))))
                .andExpect(content().string(not(containsString("<select id=\"simpleBackground\""))));
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("home-layout-without-companion")))
                .andExpect(content().string(not(containsString("home-companion"))))
                .andExpect(content().string(not(containsString("src=\"" + sealedImage + "\""))))
                .andExpect(content().string(not(containsString("封印（相棒なし）"))))
                .andExpect(content().string(not(containsString("相棒を選択する"))))
                .andExpect(content().string(not(containsString("相棒を選び直してください"))));
        save("kappa", 302);
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("home-companion")))
                .andExpect(content().string(containsString("相棒を選択する")));
        assertEquals(todos,jdbc.queryForObject("SELECT COUNT(*) FROM todos",Long.class));
    }

    @Test
    void settingsUseImageButtonsWithTheRequestedNamesAndPreserveFiveCompanionEntries() throws Exception {
        mvc.perform(get("/settings")).andExpect(status().isOk()).andExpect(result -> {
            String html=result.getResponse().getContentAsString();
            for(String label:List.of("柿色（花唐草）","藤鼠（菱文様）","藍鼠（青海波）","利休鼠（流水文様）","灰桜（七宝）",
                    "百鬼・柿色","霧・藤鼠","月・藍鼠","付喪神・利休鼠","妖怪の村・灰桜",
                    "封印（相棒なし）","河童","化け狸","古帳面の付喪神","忘れ面・継ぎ布の妖怪")) {
                assertTrue(html.contains(label),"missing label: "+label);
            }
            assertEquals(5,html.split("data-companion-choice=",-1).length-1);
            assertFalse(html.contains("<select id=\"companionCode\""));
            assertFalse(html.contains("<select id=\"backgroundKey\""));
            assertFalse(html.contains("<select id=\"simpleBackground\""));
            assertTrue(html.contains("type=\"hidden\" id=\"companionCode\""));
            assertTrue(html.contains("type=\"hidden\" id=\"backgroundKey\""));
            assertTrue(html.contains("type=\"hidden\" id=\"simpleBackground\""));
        });
        assertEquals(4,Companion.OPTIONS.size());
        assertNull(Companion.find(AppSettingsService.SEALED_COMPANION_CODE));
    }

    @Test
    void normalStillPathsExistInTheUnchangedManifestAndDebugControlsRemain() throws Exception {
        var resource=new org.springframework.core.io.ClassPathResource("static/images/companions/animation-manifest.json");
        String json=resource.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(4,Companion.OPTIONS.size());
        assertNull(Companion.find("karasumi"));
        for(var c:Companion.OPTIONS){
            assertTrue(json.contains(c.staticPath()));
            assertTrue(new org.springframework.core.io.ClassPathResource("static/images/companions/"+c.staticPath()).exists());
        }
        mvc.perform(get("/").param("companionDebug","1")).andExpect(status().isOk())
                .andExpect(content().string(containsString("companion-play")))
                .andExpect(content().string(containsString("patchwork-mask")));
    }
}
