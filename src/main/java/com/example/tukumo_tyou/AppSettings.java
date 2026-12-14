package com.example.tukumo_tyou;

public record AppSettings(String progressMode, String displayMode, String brightnessMode,
                          String backgroundKey, String companionCode, String themeColor, int workdayMask, boolean holidaysOff,
                          java.util.Map<String,Boolean> dayOverrides) {
    public AppSettings {if(dayOverrides==null)dayOverrides=java.util.Map.of();else{for(Boolean value:dayOverrides.values())java.util.Objects.requireNonNull(value);dayOverrides=java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(dayOverrides));}}
    @org.apache.ibatis.annotations.AutomapConstructor
    public AppSettings(String progressMode,String displayMode,String brightnessMode,String backgroundKey,String companionCode,String themeColor,int workdayMask,boolean holidaysOff){this(progressMode,displayMode,brightnessMode,backgroundKey,companionCode,themeColor,workdayMask,holidaysOff,java.util.Map.of());}

    public AppSettings(String progressMode, String displayMode, String brightnessMode,
                       String backgroundKey, String companionCode, String themeColor, int workdayMask) {
        this(progressMode, displayMode, brightnessMode, backgroundKey, companionCode, themeColor, workdayMask, false);
    }

    static final AppSettings DEFAULTS = new AppSettings("THREE_STEP", "SIMPLE", "LIGHT", null, null, null, 127, false);

    public boolean worksOn(int sundayBasedDay) {
        return (workdayMask & (1 << sundayBasedDay)) != 0;
    }

    public boolean worksOn(java.time.LocalDate day) {
        if(dayOverrides.containsKey(day.toString()))return dayOverrides.get(day.toString());
        return worksOn(day.getDayOfWeek().getValue() % 7);
    }

    public boolean worksOn(java.time.LocalDate day, boolean holiday) {
        if(dayOverrides.containsKey(day.toString()))return dayOverrides.get(day.toString());
        return (!holiday || !holidaysOff) && worksOn(day);
    }

    public String themeAccentStyle() {
        return themeColor != null && themeColor.matches("#[0-9a-fA-F]{6}")
                ? "--saved-theme-accent: " + themeColor : null;
    }

    public boolean isTwoStep() {
        return "TWO_STEP".equals(progressMode);
    }

    public String progressFilter(String requested) {
        if ("INCOMPLETE".equals(requested)) return requested;
        return "OVERDUE".equals(requested) || acceptsProgress(requested) ? requested : "ALL";
    }

    public boolean matchesFilter(Todo todo, String filter, java.time.LocalDate today) {
        if ("OVERDUE".equals(filter)) {
            return !Boolean.TRUE.equals(todo.getDaily())
                    && todo.getDueDate() != null && todo.getDueDate().isBefore(today)
                    && !"COMPLETED".equals(todo.getProgressStatus());
        }
        if ("INCOMPLETE".equals(filter)) return !"COMPLETED".equals(todo.getProgressStatus());
        return "ALL".equals(filter) || filter.equals(visibleProgress(todo.getProgressStatus()));
    }

    public String initialProgress() {
        return isTwoStep() ? "NOT_COMPLETED" : "NOT_STARTED";
    }

    public String visibleProgress(String stored) {
        if ("COMPLETED".equals(stored)) {
            return stored;
        }
        if (isTwoStep()) {
            return "NOT_COMPLETED";
        }
        return "IN_PROGRESS".equals(stored) ? stored : "NOT_STARTED";
    }

    public String progressLabel(String stored) {
        return switch (visibleProgress(stored)) {
            case "COMPLETED" -> "完了";
            case "IN_PROGRESS" -> "進行中";
            case "NOT_COMPLETED" -> "未完了";
            default -> "未着手";
        };
    }

    public boolean acceptsProgress(String selected) {
        return selected != null && selected.equals(visibleProgress(selected))
                && (isTwoStep() || !"NOT_COMPLETED".equals(selected));
    }
}
