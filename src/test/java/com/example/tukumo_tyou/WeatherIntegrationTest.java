package com.example.tukumo_tyou;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class WeatherIntegrationTest extends ScopedRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired AppSettingsService settings;
    @MockitoBean OpenMeteo provider;
    @Autowired WeatherService weather;

    @Test
    void regionLabelsKeepPrefecturesAndDisambiguateIdenticalNames() {
        var results = OpenMeteo.parseLocations(JsonMapper.builder().build().readTree("""
                {"results":[
                  {"name":"中央区","admin1":"東京都","country_code":"JP","latitude":35.68,"longitude":139.77},
                  {"name":"中央区","admin1":"東京都","country_code":"JP","latitude":35.69,"longitude":139.78},
                  {"name":"中央区","admin1":"北海道","country_code":"JP","latitude":43.01,"longitude":141.33},
                  {"name":"中央区","admin1":"北海道","country_code":"JP","latitude":43.01,"longitude":141.33}]}
                """));
        assertEquals(3, results.size());
        assertNotEquals(results.get(0).name(), results.get(1).name());
        assertEquals("北海道 中央区", results.get(2).name());
        when(provider.search("中央区")).thenReturn(results);
        assertEquals(List.of(results.get(1)), weather.resolveRegion(results.get(1).name()));
        assertTrue(weather.resolveRegion("東京都 中央区").isEmpty());
        assertEquals(List.of(results.get(2)), weather.resolveRegion("北海道 中央区"));
        verify(provider).search("中央区");
    }

    @Test
    void selectedMunicipalityResolvesWithoutPassingCompositeLabelToGeocoder() throws Exception {
        var kawasaki = new SharedPreferences.Site("神奈川県 川崎市",35.53,139.70);
        when(provider.search("川崎市")).thenReturn(List.of(kawasaki));
        mvc.perform(get("/api/weather/locations").param("q"," 川崎市 ")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value(kawasaki.name()));
        assertEquals(List.of(kawasaki), weather.resolveRegion(kawasaki.name()));
        verify(provider).search("川崎市");
        verify(provider, never()).search(kawasaki.name());
    }

    @Test
    void lookupSeparatesAnEmptyListFromProviderFailure() throws Exception {
        when(provider.search("該当なし")).thenReturn(List.of());
        when(provider.search("通信失敗")).thenThrow(new IllegalStateException());
        mvc.perform(get("/api/weather/locations").param("q","該当なし")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/weather/locations").param("q","通信失敗")).andExpect(status().isServiceUnavailable());
        assertThrows(IllegalStateException.class, () -> OpenMeteo.parseLocations(JsonMapper.builder().build()
                .readTree("{\"error\":true}")));
    }

    private final LocalDate today = LocalDate.now(WeatherService.TOKYO);
    private static final SharedPreferences.Site SAPPORO = new SharedPreferences.Site("北海道 札幌", 43.06, 141.35);
    private static final SharedPreferences.Site TOKYO = new SharedPreferences.Site("東京都 東京", 35.68, 139.76);

    @Test
    void sharesCachedForecastOnlyAfterEachAccountSelectsItsOwnLocation() throws Exception {
        mvc.perform(get("/api/weather")).andExpect(jsonPath("$.status").value("unconfigured"));
        select(SAPPORO);
        var owner = SecurityContextHolder.getContext().getAuthentication();
        when(provider.forecast(43.06, 141.35, today)).thenReturn(forecast());
        for (int i = 0; i < 2; i++) {
            mvc.perform(get("/api/weather")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.region").value(SAPPORO.name()))
                    .andExpect(jsonPath("$.forecast.days[0].rain").value(40));
        }
        verify(provider).forecast(43.06, 141.35, today);
        createAccountScope();
        mvc.perform(get("/api/weather")).andExpect(jsonPath("$.status").value("unconfigured"));
        select(SAPPORO);
        mvc.perform(get("/api/weather")).andExpect(jsonPath("$.region").value(SAPPORO.name()));
        verify(provider, times(1)).forecast(43.06, 141.35, today);
        select(TOKYO);
        when(provider.forecast(35.68, 139.76, today)).thenReturn(forecast());
        mvc.perform(get("/api/weather")).andExpect(jsonPath("$.region").value(TOKYO.name()));
        SecurityContextHolder.getContext().setAuthentication(owner);
        mvc.perform(get("/api/weather")).andExpect(jsonPath("$.region").value(SAPPORO.name()));
    }

    @Test
    void retainsSelectedRegionWhenDisabledAndRejectsAnOlderSettingsRevision() throws Exception {
        select(TOKYO);
        var loaded = settings.load();
        var saved = settings.sharedView(loaded);
        var original = saved.preferences();
        var disabled = new SharedPreferences(original.morning(), original.evening(), original.voice(),
                new SharedPreferences.Weather(false, false, false, TOKYO));
        assertTrue(settings.saveShared(loaded.settings(), loaded.buttonStyle(), loaded, saved.revision(), disabled, false));
        assertFalse(settings.saveShared(loaded.settings(), loaded.buttonStyle(), loaded, saved.revision(), original, false));
        assertEquals(disabled.weather(), settings.sharedView(settings.load()).preferences().weather());
        mvc.perform(get("/api/weather")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("disabled"))
                .andExpect(jsonPath("$.region").doesNotExist());
        verifyNoInteractions(provider);
    }

    @Test
    void servesSevenCalendarCellsFromSundayAcrossYearBoundary() throws Exception {
        String html = mvc.perform(get("/calendar").param("view", "week").param("date", "2026-12-31"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(html.contains("data-view=\"week\""));
        assertTrue(html.contains("data-from=\"2026-12-27\""));
        assertTrue(html.contains("data-to=\"2027-01-02\""));
        assertEquals(7, java.util.regex.Pattern.compile("data-date=\"[0-9-]+\"").matcher(html).results().count());
        int sunday = html.indexOf("role=\"columnheader\">日</div>");
        assertTrue(sunday >= 0 && html.indexOf("role=\"columnheader\">土</div>") > sunday);
        assertTrue(html.contains("date=2026-12-20"));
        assertTrue(html.contains("date=2027-01-03"));
        verifyNoInteractions(provider);
    }

    @Test
    void leavesExistingPagesUsableWhenTheProviderFailsAndCachesSearches() throws Exception {
        select(new SharedPreferences.Site("大阪府 大阪市", 34.69, 135.50));
        when(provider.forecast(34.69, 135.50, today)).thenThrow(new IllegalStateException());
        mvc.perform(get("/api/weather")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("unavailable"))
                .andExpect(jsonPath("$.forecast").doesNotExist());
        mvc.perform(get("/api/weather")).andExpect(status().isServiceUnavailable());
        verify(provider).forecast(34.69, 135.50, today);
        mvc.perform(get("/api/todos")).andExpect(status().isOk());
        mvc.perform(get("/calendar")).andExpect(status().isOk());
        when(provider.search("東京")).thenReturn(List.of(TOKYO));
        for (int i = 0; i < 2; i++) {
            mvc.perform(get("/api/weather/locations").param("q", "東京"))
                    .andExpect(jsonPath("$[0].name").value(TOKYO.name()));
        }
        verify(provider).search("東京");
        mvc.perform(get("/api/weather/locations").param("q", "京")).andExpect(status().isBadRequest());
    }

    @Test
    void parsesOnlyTheTokyoForecastWindowAndKeepsMissingValuesDistinctFromZero() {
        String raw = """
                {"daily":{"time":["2026-12-08","2026-12-09","2026-12-10","2026-12-16"],
                 "weather_code":[0,61,null,0],"temperature_2m_max":[20,13,null,20],
                 "precipitation_probability_max":[0,0,null,0],"wind_speed_10m_max":[2,4,null,2]},
                 "current":{"time":"2026-12-09T12:15","relative_humidity_2m":64},
                 "hourly":{"time":["2026-12-09T12:00"],"precipitation_probability":[28]}}
                """;
        var data = OpenMeteo.parseForecast(JsonMapper.builder().build().readTree(raw),
                LocalDate.of(2026, 12, 9), Instant.parse("2026-12-09T03:20:00Z"));
        assertEquals(1, data.days().size());
        assertEquals("雨", data.days().getFirst().weather());
        assertEquals(0, data.days().getFirst().rain());
        assertNull(data.days().getFirst().low());
        assertEquals(64, data.current().humidity());
        assertEquals(28, data.current().hourlyRain());
        assertNull(data.current().temperature());
    }

    private OpenMeteo.Forecast forecast() {
        return new OpenMeteo.Forecast(Instant.now(), null, List.of(
                new OpenMeteo.Day(today, "雨", "☂", 18.0, 10.0, 40.0, 3.0)));
    }

    private void select(SharedPreferences.Site site) {
        var loaded = settings.load();
        var view = settings.sharedView(loaded);
        var defaults = view.preferences();
        assertTrue(settings.saveShared(loaded.settings(), loaded.buttonStyle(), loaded, view.revision(),
                new SharedPreferences(defaults.morning(), defaults.evening(), defaults.voice(),
                        new SharedPreferences.Weather(true, true, true, site)), false));
    }
}
