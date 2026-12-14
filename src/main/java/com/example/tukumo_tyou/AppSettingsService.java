package com.example.tukumo_tyou;

import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppSettingsService {

    public record Background(String key, String label) {}
    public record Theme(String value, String label) {}
    public static final String SEALED_COMPANION_CODE = "sealed";
    public static final String SEALED_COMPANION_IMAGE_URL = "/images/companions/sealed/companion-sealed-scroll-512-with-seal.png";
    public static final List<Theme> THEMES = List.of(
            new Theme("#cf7d3c", "柿色（花唐草）"), new Theme("#8874a6", "藤鼠（菱文様）"),
            new Theme("#587c9f", "藍鼠（青海波）"), new Theme("#7c8564", "利休鼠（流水文様）"),
            new Theme("#c66f83", "灰桜（七宝）"));
    public record Loaded(AppSettings settings, boolean available, ButtonStyle buttonStyle,
                         boolean canSaveButtonStyle, AppSettingsMapper.SharedRow shared) {}

    public record SharedView(boolean available, String revision, boolean initialized,
                             SharedPreferences preferences, String companionCode, int workdayMask,
                         boolean holidaysOff, boolean twoStep,java.util.Map<String,Boolean> dayOverrides) {}

    public SharedView sharedView(Loaded loaded) {
        var row = loaded.shared();
        var settings = loaded.settings();
        boolean initialized = row != null && row.preferencesJson() != null;
        return new SharedView(loaded.available(), row == null ? "0" : Long.toString(row.revision()), initialized,
                initialized ? SharedPreferences.parse(row.preferencesJson()) : SharedPreferences.DEFAULTS,
                settings.companionCode(), settings.workdayMask(), settings.holidaysOff(), settings.isTwoStep(),settings.dayOverrides());
    }

    public static final List<Background> BACKGROUNDS = List.of(
            new Background("hyakki-orange", "百鬼・柿色"),
            new Background("mist-purple", "霧・藤鼠"),
            new Background("moon-blue", "月・藍鼠"),
            new Background("tsukumogami-green", "付喪神・利休鼠"),
            new Background("yokai-village-pink", "妖怪の村・灰桜"));

    private final AppSettingsMapper mapper;

    public AppSettingsService(AppSettingsMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Loaded load() {
        try {
            AppSettings stored = mapper.find(AccountScope.id());
            boolean canSaveButtonStyle = mapper.hasButtonStyle();
            ButtonStyle savedStyle = canSaveButtonStyle ? mapper.findButtonStyle(AccountScope.id()) : null;
            ButtonStyle buttonStyle = savedStyle == null ? ButtonStyle.HITODAMA : savedStyle;
            var shared = mapper.findShared(AccountScope.id());
            if (stored == null) {
                return new Loaded(AppSettings.DEFAULTS, true, buttonStyle, canSaveButtonStyle, shared);
            }
            return new Loaded(new AppSettings(
                    stored.isTwoStep() ? "TWO_STEP" : "THREE_STEP",
                    "YOKAI".equals(stored.displayMode()) ? "YOKAI" : "SIMPLE",
                    "DARK".equals(stored.brightnessMode()) ? "DARK" : "LIGHT",
                    validBackground(stored.backgroundKey()) ? stored.backgroundKey() : null,
                    stored.companionCode(), stored.themeColor(), stored.workdayMask(), stored.holidaysOff(),
                    mapper.dayOverrides(AccountScope.id()).stream().collect(java.util.stream.Collectors.toMap(AppSettingsMapper.DayOverride::date,AppSettingsMapper.DayOverride::working))), true, buttonStyle, canSaveButtonStyle, shared);
        } catch (DataAccessException e) {
            return new Loaded(AppSettings.DEFAULTS, false, ButtonStyle.HITODAMA, false, null);
        }
    }

    public boolean valid(AppSettings candidate, AppSettings current) {
        try{if(candidate.dayOverrides().size()>3660)return false;for(String date:candidate.dayOverrides().keySet()){var day=java.time.LocalDate.parse(date);if(day.getYear()<1||day.getYear()>9999)return false;}}catch(RuntimeException ex){return false;}
        return oneOf(candidate.progressMode(), "TWO_STEP", "THREE_STEP")
                && oneOf(candidate.displayMode(), "SIMPLE", "YOKAI")
                && oneOf(candidate.brightnessMode(), "LIGHT", "DARK")
                && (candidate.themeColor() == null || THEMES.stream().anyMatch(t -> t.value().equals(candidate.themeColor()))
                    || candidate.themeColor().equals(current.themeColor()))
                && (candidate.backgroundKey() == null || validBackground(candidate.backgroundKey()))
                && (candidate.companionCode() == null
                    || SEALED_COMPANION_CODE.equals(candidate.companionCode())
                    || Companion.find(candidate.companionCode()) != null
                    || candidate.companionCode().equals(current.companionCode()));
    }

    public void save(AppSettings settings, ButtonStyle buttonStyle, Loaded loaded) {
        mapper.save(settings, loaded.canSaveButtonStyle() ? buttonStyle : null, AccountScope.id());
    }

    @Transactional
    public boolean saveShared(AppSettings settings, ButtonStyle buttonStyle, Loaded loaded,
                              String expectedRevision, SharedPreferences preferences, boolean initialOnly) {
        var current = mapper.lockShared(AccountScope.id());
        String revision = current == null ? "0" : Long.toString(current.revision());
        if (!revision.equals(expectedRevision)
                || (initialOnly && current != null && current.preferencesJson() != null)) {
            return false;
        }
        save(settings, buttonStyle, loaded);
        if (preferences != null) mapper.saveShared(SharedPreferences.json(preferences), AccountScope.id());
        return true;
    }

    private static boolean validBackground(String value) {
        return BACKGROUNDS.stream().anyMatch(background -> background.key().equals(value));
    }
    @Transactional public void setDayOverride(java.time.LocalDate date,String mode,String revision){
        if(date==null||date.getYear()<1||date.getYear()>9999||!java.util.List.of("WORK","OFF","DEFAULT").contains(mode))throw new IllegalArgumentException("日付・勤務設定を確認してください。");
        var current=mapper.lockShared(AccountScope.id());if(current==null||!Long.toString(current.revision()).equals(revision))throw new IllegalArgumentException("別端末で設定が更新されました。開き直してください。");
        if(mode.equals("DEFAULT"))mapper.removeDayOverride(AccountScope.id(),date);
        else{var overrides=mapper.dayOverrides(AccountScope.id());if(overrides.size()>=3660&&overrides.stream().noneMatch(o->o.date().equals(date.toString())))throw new IllegalArgumentException("試作上限は日別例外3660件です。");mapper.putDayOverride(AccountScope.id(),date,mode.equals("WORK"));}
        mapper.bumpRevision(AccountScope.id());
    }
    @Transactional public void mergeDayOverrides(java.util.Map<String,Boolean> overrides){var dates=new java.util.HashSet<String>();mapper.dayOverrides(AccountScope.id()).forEach(d->dates.add(d.date()));dates.addAll(overrides.keySet());if(dates.size()>3660)throw new IllegalArgumentException("日別例外の追加後件数が3660件を超えます。");for(var entry:overrides.entrySet())mapper.putDayOverride(AccountScope.id(),java.time.LocalDate.parse(entry.getKey()),entry.getValue());mapper.bumpRevision(AccountScope.id());}

    private static boolean oneOf(String value, String first, String second) {
        return first.equals(value) || second.equals(value);
    }
}
