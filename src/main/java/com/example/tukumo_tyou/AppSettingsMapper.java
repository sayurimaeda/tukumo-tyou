package com.example.tukumo_tyou;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AppSettingsMapper {
    record DayOverride(String date,boolean working) {}
    @Select("SELECT CAST(work_date AS CHAR) AS date, working FROM workday_override WHERE owner_id=#{owner}")
    java.util.List<DayOverride> dayOverrides(long owner);
    @Insert("INSERT INTO workday_override(owner_id,work_date,working) VALUES(#{owner},#{date},#{working}) ON DUPLICATE KEY UPDATE working=#{working}")
    void putDayOverride(@Param("owner")long owner,@Param("date")java.time.LocalDate date,@Param("working")boolean working);
    @org.apache.ibatis.annotations.Delete("DELETE FROM workday_override WHERE owner_id=#{owner} AND work_date=#{date}")
    void removeDayOverride(@Param("owner")long owner,@Param("date")java.time.LocalDate date);
    @Update("UPDATE app_settings SET settings_revision=settings_revision+1 WHERE owner_id=#{owner}")
    void bumpRevision(long owner);
    record SharedRow(long revision, String preferencesJson) {}

    @Select("""
            SELECT settings_revision AS revision, CAST(shared_preferences AS CHAR) AS preferencesJson
            FROM app_settings WHERE owner_id = #{ownerId}
            """)
    SharedRow findShared(long ownerId);

    @Select("""
            SELECT settings_revision AS revision, CAST(shared_preferences AS CHAR) AS preferencesJson
            FROM app_settings WHERE owner_id = #{ownerId} FOR UPDATE
            """)
    SharedRow lockShared(long ownerId);

    @Update("UPDATE app_settings SET shared_preferences = #{json} WHERE owner_id = #{ownerId}")
    void saveShared(@Param("json") String json, @Param("ownerId") long ownerId);

    @Select("""
            SELECT progress_mode AS progressMode, display_mode AS displayMode,
                   brightness_mode AS brightnessMode, background_key AS backgroundKey,
                   companion_code AS companionCode, theme_color AS themeColor, workday_mask AS workdayMask,
                   holidays_off AS holidaysOff
            FROM app_settings WHERE owner_id = #{ownerId}
            """)
    AppSettings find(long ownerId);

    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'app_settings' AND COLUMN_NAME = 'button_style'
            )
            """)
    boolean hasButtonStyle();

    @Select("SELECT button_style FROM app_settings WHERE owner_id = #{ownerId}")
    ButtonStyle findButtonStyle(long ownerId);

    @Insert("""
            <script>
            INSERT INTO app_settings (owner_id, progress_mode, display_mode, brightness_mode,
                                      background_key, companion_code, workday_mask, theme_color, holidays_off
                                      <if test="buttonStyle != null">, button_style</if>)
            VALUES (#{ownerId}, #{settings.progressMode}, #{settings.displayMode}, #{settings.brightnessMode},
                    #{settings.backgroundKey}, #{settings.companionCode}, #{settings.workdayMask}, #{settings.themeColor}, #{settings.holidaysOff}
                    <if test="buttonStyle != null">, #{buttonStyle}</if>)
            ON DUPLICATE KEY UPDATE progress_mode = #{settings.progressMode}, display_mode = #{settings.displayMode},
                brightness_mode = #{settings.brightnessMode}, background_key = #{settings.backgroundKey},
                companion_code = #{settings.companionCode}, workday_mask = #{settings.workdayMask}, theme_color = #{settings.themeColor}, holidays_off = #{settings.holidaysOff}
                , settings_revision = settings_revision + 1
                <if test="buttonStyle != null">, button_style = #{buttonStyle}</if>
            </script>
            """)
    void save(@Param("settings") AppSettings settings, @Param("buttonStyle") ButtonStyle buttonStyle, @Param("ownerId") long ownerId);
}
