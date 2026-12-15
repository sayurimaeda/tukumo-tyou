package com.example.tukumo_tyou;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public record SharedPreferences(Notice morning, Notice evening, Voice voice, Weather weather, NoticeOptions noticeOptions,
                                Boolean templateSuggestions, Boolean reportsEnabled) {
    public SharedPreferences(Notice morning, Notice evening, Voice voice, Weather weather, NoticeOptions options, Boolean suggestions) {
        this(morning,evening,voice,weather,options,suggestions,false);
    }
    public SharedPreferences(Notice morning, Notice evening, Voice voice, Weather weather, NoticeOptions options) {
        this(morning, evening, voice, weather, options, true);
    }
    public SharedPreferences {
        if (reportsEnabled == null) reportsEnabled = false;
        if (noticeOptions == null) noticeOptions = NOTICE_DEFAULTS;
        if (templateSuggestions == null) templateSuggestions = true; // backups made before the prototype
    }
    public record NoticeOptions(boolean tomorrow,boolean near,boolean overdue,int days) {}
    public static final NoticeOptions NOTICE_DEFAULTS=new NoticeOptions(false,false,false,3);
    public SharedPreferences(Notice morning,Notice evening,Voice voice,Weather weather){this(morning,evening,voice,weather,NOTICE_DEFAULTS);}
    public record Notice(boolean enabled, String time) {}
    public record Voice(String voiceMode, String toneMode, BigDecimal rate, BigDecimal pitch) {}
    public record Site(String name, double latitude, double longitude) {}
    public record Weather(boolean enabled, boolean calendar, boolean morning, Site site) {
        static final Weather DEFAULTS = new Weather(true, true, false, null);
    }
    public SharedPreferences(Notice morning, Notice evening, Voice voice) {
        this(morning, evening, voice, Weather.DEFAULTS);
    }
    public static final SharedPreferences DEFAULTS = new SharedPreferences(
            new Notice(true, "07:00"), new Notice(true, "16:30"), new Voice("companion", "companion", null, null));
    private static final Pattern TIME = Pattern.compile("(?:[01]\\d|2[0-3]):[0-5]\\d");
    private static final BigDecimal MIN = new BigDecimal("0.75");
    private static final BigDecimal MAX = new BigDecimal("1.25");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static SharedPreferences parse(String json) {
        return parse(json, Weather.DEFAULTS);
    }

    static SharedPreferences parse(String json, Weather fallbackWeather) {
        return parse(json, fallbackWeather, true);
    }

    static SharedPreferences parse(String json, Weather fallbackWeather, boolean fallbackSuggestions) {
        return parse(json, fallbackWeather, fallbackSuggestions, false);
    }

    static SharedPreferences parse(String json, Weather fallbackWeather, boolean fallbackSuggestions, boolean fallbackReports) {
        if (json.length() > 2048) throw new IllegalArgumentException("Preferences payload is too large");
        JsonNode root = JSON.readTree(json);
        JsonNode voice = root.path("voice");
        JsonNode reports = root.path("reportsEnabled");
        if (!reports.isMissingNode() && !reports.isBoolean()) throw new IllegalArgumentException("Invalid report setting");
        JsonNode suggestions = root.path("templateSuggestions");
        if (!suggestions.isMissingNode() && !suggestions.isBoolean()) throw new IllegalArgumentException("Invalid suggestion setting");
        return new SharedPreferences(notice(root.path("morning")), notice(root.path("evening")),
                new Voice(mode(voice.path("voiceMode")), mode(voice.path("toneMode")),
                        adjustment(voice.path("rate")), adjustment(voice.path("pitch"))),
                root.path("weather").isMissingNode() ? fallbackWeather : weather(root.path("weather")),
                options(root.path("noticeOptions")), suggestions.asBoolean(fallbackSuggestions), reports.asBoolean(fallbackReports));
    }

    private static NoticeOptions options(JsonNode node) {
        if(node.isMissingNode())return NOTICE_DEFAULTS;
        if(!node.path("tomorrow").isBoolean()||!node.path("near").isBoolean()||!node.path("overdue").isBoolean()
                ||!node.path("days").isInt()||!java.util.List.of(1,3,7).contains(node.path("days").asInt()))throw new IllegalArgumentException("Invalid notice options");
        return new NoticeOptions(node.path("tomorrow").asBoolean(),node.path("near").asBoolean(),node.path("overdue").asBoolean(),node.path("days").asInt());
    }

    static String json(Object value) {
        return JSON.writeValueAsString(value);
    }

    private static Notice notice(JsonNode node) {
        JsonNode time = node.path("time");
        JsonNode enabled = node.path("enabled");
        if (!time.isString() || !TIME.matcher(time.asString()).matches() || !enabled.isBoolean()) {
            throw new IllegalArgumentException("Invalid notice settings");
        }
        return new Notice(enabled.asBoolean(), time.asString());
    }

    private static String mode(JsonNode node) {
        if (!node.isString() || !("companion".equals(node.asString()) || "standard".equals(node.asString()))) {
            throw new IllegalArgumentException("Invalid voice mode");
        }
        return node.asString();
    }

    private static Weather weather(JsonNode node) {
        if (!node.path("enabled").isBoolean() || !node.path("calendar").isBoolean() || !node.path("morning").isBoolean()) {
            throw new IllegalArgumentException("Invalid weather switches");
        }
        JsonNode item = node.path("site");
        Site site = null;
        if (!item.isNull()) {
            JsonNode name = item.path("name");
            JsonNode lat = item.path("latitude");
            JsonNode lon = item.path("longitude");
            if (!name.isString() || !lat.isNumber() || !lon.isNumber() || !validSite(name.asString(), lat.asDouble(), lon.asDouble())) {
                throw new IllegalArgumentException("Invalid weather location");
            }
            site = new Site(name.asString(), lat.asDouble(), lon.asDouble());
        }
        return new Weather(node.path("enabled").asBoolean(), node.path("calendar").asBoolean(),
                node.path("morning").asBoolean(), site);
    }

    static boolean validSite(String name, double lat, double lon) {
        return !name.isBlank() && name.length() <= 120 && name.chars().noneMatch(Character::isISOControl)
                && lat >= 20 && lat <= 46 && lon >= 122 && lon <= 155;
    }

    private static BigDecimal adjustment(JsonNode node) {
        if (node.isNull()) return null;
        if (!node.isNumber()) throw new IllegalArgumentException("Invalid voice adjustment");
        BigDecimal number = node.decimalValue();
        if (number.compareTo(MIN) < 0 || number.compareTo(MAX) > 0
                || number.remainder(new BigDecimal("0.05")).signum() != 0) {
            throw new IllegalArgumentException("Invalid voice adjustment");
        }
        return number.setScale(2);
    }
}
