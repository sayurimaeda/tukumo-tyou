package com.example.tukumo_tyou;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AppSettingsMapper {

    @Select("""
            SELECT progress_mode AS progressMode, display_mode AS displayMode,
                   brightness_mode AS brightnessMode, background_key AS backgroundKey,
                   companion_code AS companionCode, theme_color AS themeColor, workday_mask AS workdayMask,
                   holidays_off AS holidaysOff
            FROM app_settings WHERE settings_id = 1
            """)
    AppSettings find();

    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'app_settings' AND COLUMN_NAME = 'button_style'
            )
            """)
    boolean hasButtonStyle();

    @Select("SELECT button_style FROM app_settings WHERE settings_id = 1")
    ButtonStyle findButtonStyle();

    @Insert("""
            <script>
            INSERT INTO app_settings (settings_id, progress_mode, display_mode, brightness_mode,
                                      background_key, companion_code, workday_mask, theme_color, holidays_off
                                      <if test="buttonStyle != null">, button_style</if>)
            VALUES (1, #{settings.progressMode}, #{settings.displayMode}, #{settings.brightnessMode},
                    #{settings.backgroundKey}, #{settings.companionCode}, #{settings.workdayMask}, #{settings.themeColor}, #{settings.holidaysOff}
                    <if test="buttonStyle != null">, #{buttonStyle}</if>)
            ON DUPLICATE KEY UPDATE progress_mode = #{settings.progressMode}, display_mode = #{settings.displayMode},
                brightness_mode = #{settings.brightnessMode}, background_key = #{settings.backgroundKey},
                companion_code = #{settings.companionCode}, workday_mask = #{settings.workdayMask}, theme_color = #{settings.themeColor}, holidays_off = #{settings.holidaysOff}
                <if test="buttonStyle != null">, button_style = #{buttonStyle}</if>
            </script>
            """)
    void save(@Param("settings") AppSettings settings, @Param("buttonStyle") ButtonStyle buttonStyle);
}
