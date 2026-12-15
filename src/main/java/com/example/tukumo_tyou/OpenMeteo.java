package com.example.tukumo_tyou;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("!portfolio")
class OpenMeteo {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private long minute = -1;
    private long day = -1;
    private int minuteCalls;
    private int dayCalls;

    record Day(@NotNull LocalDate date, @Size(max = 24) String weather, @Size(max = 12) String icon, Double high, Double low,
               Double rain, Double wind) {}
    record Current(String time, Double temperature, Double humidity, Double wind,
                   String forecastHour, Double hourlyRain) {}
    record Forecast(Instant fetchedAt, Current current, List<Day> days) {}

    Forecast forecast(double latitude, double longitude, LocalDate today) {
        String url = "https://api.open-meteo.com/v1/forecast?latitude=" + latitude + "&longitude=" + longitude
                + "&timezone=Asia%2FTokyo&forecast_days=7&temperature_unit=celsius&wind_speed_unit=ms"
                + "&current=temperature_2m,relative_humidity_2m,wind_speed_10m"
                + "&hourly=precipitation_probability"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max";
        return parseForecast(get(url), today, Instant.now());
    }

    List<SharedPreferences.Site> search(String query) {
        var matches = findLocations(query);
        if (!matches.isEmpty() || !query.matches("[\\p{IsHan}ぁ-んァ-ヶー]+") || query.matches(".*[都道府県市区町村]$")) return matches;
        String suffix = switch (query) {
            case "東京" -> "都";
            case "大阪", "京都" -> "府";
            default -> "市";
        };
        return findLocations(query + suffix);
    }

    private List<SharedPreferences.Site> findLocations(String query) {
        JsonNode root = get("https://geocoding-api.open-meteo.com/v1/search?countryCode=JP&language=ja&count=10&name="
                + URLEncoder.encode(query, StandardCharsets.UTF_8));
        return parseLocations(root);
    }

    static List<SharedPreferences.Site> parseLocations(JsonNode root) {
        if (!root.isObject() || root.path("error").asBoolean(false)
                || (root.has("results") && !root.path("results").isArray())) {
            throw new IllegalStateException("Invalid geocoding response");
        }
        List<SharedPreferences.Site> results = new ArrayList<>();
        for (JsonNode item : root.path("results")) {
            String name = item.path("name").asString("");
            String prefecture = item.path("admin1").asString("");
            if (!"JP".equals(item.path("country_code").asString()) || name.isBlank()) continue;
            String label = prefecture.isBlank() || prefecture.equals(name) ? name : prefecture + " " + name;
            double lat = item.path("latitude").asDouble(Double.NaN);
            double lon = item.path("longitude").asDouble(Double.NaN);
            if (SharedPreferences.validSite(label, lat, lon)) {
                var site = new SharedPreferences.Site(label, rounded(lat), rounded(lon));
                if (!results.contains(site)) results.add(site);
            }
        }
        // The site workspace stores only a label. Disambiguate identical names with returned coordinates.
        return results.stream().map(site -> {
            if (results.stream().filter(other -> other.name().equals(site.name())).count() == 1) return site;
            String label = site.name() + "（" + site.latitude() + ", " + site.longitude() + "）";
            return new SharedPreferences.Site(label, site.latitude(), site.longitude());
        }).filter(site -> site.name().length() <= 100).toList();
    }

    static double rounded(double value) { return Math.round(value * 1000) / 1000.0; }

    static Forecast parseForecast(JsonNode root, LocalDate today, Instant fetchedAt) {
        JsonNode daily = root.path("daily");
        List<Day> days = new ArrayList<>();
        for (int i = 0; i < daily.path("time").size(); i++) {
            LocalDate date = LocalDate.parse(daily.path("time").path(i).asString());
            if (date.isBefore(today) || date.isAfter(today.plusDays(6))) continue;
            JsonNode code = daily.path("weather_code").path(i);
            String[] kind = condition(code.isIntegralNumber() ? code.asInt() : -1);
            var day = new Day(date, kind[0], kind[1], number(daily.path("temperature_2m_max").path(i)),
                    number(daily.path("temperature_2m_min").path(i)),
                    number(daily.path("precipitation_probability_max").path(i)), number(daily.path("wind_speed_10m_max").path(i)));
            if (day.weather() != null || day.high() != null || day.low() != null || day.rain() != null || day.wind() != null) {
                days.add(day);
            }
        }
        if (days.isEmpty()) throw new IllegalStateException("Daily forecast unavailable");
        days.sort(java.util.Comparator.comparing(Day::date));
        JsonNode current = root.path("current");
        String time = current.path("time").asString("");
        Current snapshot = null;
        if (time.matches(today + "T[0-9]{2}:[0-9]{2}")) {
            String hour = time.substring(0, 13) + ":00";
            JsonNode hourly = root.path("hourly");
            Double rain = null;
            for (int i = 0; i < hourly.path("time").size(); i++) {
                if (hour.equals(hourly.path("time").path(i).asString())) {
                    rain = number(hourly.path("precipitation_probability").path(i));
                    break;
                }
            }
            snapshot = new Current(time, number(current.path("temperature_2m")), number(current.path("relative_humidity_2m")),
                    number(current.path("wind_speed_10m")), rain == null ? null : hour, rain);
        }
        return new Forecast(fetchedAt, snapshot, List.copyOf(days));
    }

    private static Double number(JsonNode node) {
        return node.isNumber() && Double.isFinite(node.asDouble()) ? node.asDouble() : null;
    }

    private static String[] condition(int code) {
        return switch (code) {
            case 0 -> new String[]{"晴れ", "☀"};
            case 1, 2 -> new String[]{"晴れ時々曇り", "⛅"};
            case 3 -> new String[]{"曇り", "☁"};
            case 45, 48 -> new String[]{"霧", "🌫"};
            case 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> new String[]{"雨", "☂"};
            case 71, 73, 75, 77, 85, 86 -> new String[]{"雪", "❄"};
            case 95, 96, 99 -> new String[]{"雷雨", "⚡"};
            default -> new String[]{null, null};
        };
    }

    private JsonNode get(String url) {
        reserveCall();
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).GET().build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) throw new IllegalStateException("Weather provider unavailable");
            JsonNode root = JSON.readTree(response.body());
            if (root == null || !root.isObject() || root.path("error").asBoolean(false)) {
                throw new IllegalStateException("Invalid weather provider response");
            }
            return root;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Weather request interrupted", e);
        } catch (IOException e) {
            throw new IllegalStateException("Weather connection unavailable", e);
        }
    }

    private synchronized void reserveCall() {
        long now = Instant.now().getEpochSecond();
        if (minute != now / 60) { minute = now / 60; minuteCalls = 0; }
        if (day != now / 86400) { day = now / 86400; dayCalls = 0; }
        if (minuteCalls >= 20 || dayCalls >= 750) throw new IllegalStateException("Weather request budget reached");
        minuteCalls++;
        dayCalls++;
    }
}
