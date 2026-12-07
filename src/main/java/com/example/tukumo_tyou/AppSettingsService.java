package com.example.tukumo_tyou;

import java.util.List;
import java.util.Set;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
public class AppSettingsService {

    public record Background(String key, String label) {}
    public record Theme(String value, String label) {}
    public static final List<Theme> THEMES = List.of(
            new Theme("#cf7d3c", "オレンジ"), new Theme("#8874a6", "パープル"),
            new Theme("#587c9f", "ブルー"), new Theme("#7c8564", "グリーン"),
            new Theme("#c66f83", "ピンク"));
    public record Loaded(AppSettings settings, boolean available, ButtonStyle buttonStyle,
                         boolean canSaveButtonStyle) {}

    public static final List<Background> BACKGROUNDS = List.of(
            new Background("hyakki-orange", "百鬼・オレンジ"),
            new Background("mist-purple", "霧・パープル"),
            new Background("moon-blue", "月・ブルー"),
            new Background("tsukumogami-green", "付喪神・グリーン"),
            new Background("yokai-village-pink", "妖怪の村・ピンク"));
    private static final Set<String> COMPANIONS = Set.of("A", "B", "C");

    private final AppSettingsMapper mapper;

    public AppSettingsService(AppSettingsMapper mapper) {
        this.mapper = mapper;
    }

    public Loaded load() {
        try {
            AppSettings stored = mapper.find();
            boolean canSaveButtonStyle = mapper.hasButtonStyle();
            ButtonStyle savedStyle = canSaveButtonStyle ? mapper.findButtonStyle() : null;
            ButtonStyle buttonStyle = savedStyle == null ? ButtonStyle.HITODAMA : savedStyle;
            if (stored == null) {
                return new Loaded(AppSettings.DEFAULTS, true, buttonStyle, canSaveButtonStyle);
            }
            return new Loaded(new AppSettings(
                    stored.isTwoStep() ? "TWO_STEP" : "THREE_STEP",
                    "YOKAI".equals(stored.displayMode()) ? "YOKAI" : "SIMPLE",
                    "DARK".equals(stored.brightnessMode()) ? "DARK" : "LIGHT",
                    validBackground(stored.backgroundKey()) ? stored.backgroundKey() : null,
                    stored.companionCode(), stored.themeColor(), stored.workdayMask()), true, buttonStyle, canSaveButtonStyle);
        } catch (DataAccessException e) {
            return new Loaded(AppSettings.DEFAULTS, false, ButtonStyle.HITODAMA, false);
        }
    }

    public boolean valid(AppSettings candidate, AppSettings current) {
        return oneOf(candidate.progressMode(), "TWO_STEP", "THREE_STEP")
                && oneOf(candidate.displayMode(), "SIMPLE", "YOKAI")
                && oneOf(candidate.brightnessMode(), "LIGHT", "DARK")
                && (candidate.themeColor() == null || THEMES.stream().anyMatch(t -> t.value().equals(candidate.themeColor()))
                    || candidate.themeColor().equals(current.themeColor()))
                && (candidate.backgroundKey() == null || validBackground(candidate.backgroundKey()))
                && (candidate.companionCode() == null
                    || COMPANIONS.contains(candidate.companionCode())
                    || candidate.companionCode().equals(current.companionCode()));
    }

    public void save(AppSettings settings, ButtonStyle buttonStyle, Loaded loaded) {
        mapper.save(settings, loaded.canSaveButtonStyle() ? buttonStyle : null);
    }

    private static boolean validBackground(String value) {
        return BACKGROUNDS.stream().anyMatch(background -> background.key().equals(value));
    }

    private static boolean oneOf(String value, String first, String second) {
        return first.equals(value) || second.equals(value);
    }
}
