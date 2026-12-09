package com.example.tukumo_tyou;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!portfolio")
class WeatherController {
    private final AppSettingsService settings;
    private final WeatherService weather;

    WeatherController(AppSettingsService settings, WeatherService weather) {
        this.settings = settings;
        this.weather = weather;
    }

    record Result(String status, String region, OpenMeteo.Forecast forecast) {}

    @GetMapping("/api/weather")
    ResponseEntity<Result> forecast() {
        var loaded = settings.load();
        if (!loaded.available()) return unavailable(null);
        var choice = settings.sharedView(loaded).preferences().weather();
        if (!choice.enabled()) return result("disabled", null, null);
        if (choice.site() == null) return result("unconfigured", null, null);
        try {
            return result("ready", choice.site().name(), weather.forecast(choice.site()));
        } catch (RuntimeException ignored) {
            return unavailable(choice.site().name());
        }
    }

    @GetMapping("/api/weather/locations")
    ResponseEntity<List<SharedPreferences.Site>> locations(@RequestParam String q) {
        String keyword = q.strip();
        if (keyword.length() < 2 || keyword.length() > 60 || keyword.chars().anyMatch(Character::isISOControl)) {
            return ResponseEntity.badRequest().build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(weather.search(keyword));
        } catch (RuntimeException ignored) {
            return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        }
    }

    private ResponseEntity<Result> result(String status, String region, OpenMeteo.Forecast forecast) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Result(status, region, forecast));
    }

    private ResponseEntity<Result> unavailable(String region) {
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(new Result("unavailable", region, null));
    }
}
