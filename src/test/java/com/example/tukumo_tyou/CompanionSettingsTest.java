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
@AutoConfigureMockMvc
@Transactional
class CompanionSettingsTest {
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
    void allFourPersistReloadAndRenderTheirStillImagesWithoutChangingOtherSettings() throws Exception {
        var original=settings.load().settings();
        long todos=jdbc.queryForObject("SELECT COUNT(*) FROM todos",Long.class);
        for(var c:Companion.OPTIONS){
            save(c.id(),302);
            assertEquals(c.id(),settings.load().settings().companionCode());
            assertEquals(c.id(),jdbc.queryForObject("SELECT companion_code FROM app_settings WHERE settings_id=1",String.class));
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
            jdbc.update("UPDATE app_settings SET companion_code=? WHERE settings_id=1",legacy);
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
