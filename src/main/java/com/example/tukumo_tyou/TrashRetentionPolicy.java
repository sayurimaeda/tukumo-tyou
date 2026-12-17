package com.example.tukumo_tyou;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Retention calculations use wall-clock Japan time and never infer unknown legacy dates. */
public final class TrashRetentionPolicy {
    public static final int RETENTION_DAYS = 30;
    public static final int WARNING_DAYS = 3;
    public static final ZoneId ZONE = ZoneId.of("Asia/Tokyo");

    private TrashRetentionPolicy() {}

    public static LocalDateTime expiresAt(LocalDateTime movedAt) {
        return movedAt == null ? null : movedAt.plusDays(RETENTION_DAYS);
    }

    /** Returns -1 for an unknown legacy expiry, otherwise a ceiling day count clamped at zero. */
    public static long daysRemaining(LocalDateTime now, LocalDateTime expiresAt) {
        if (expiresAt == null) return -1;
        Duration remaining = Duration.between(now, expiresAt);
        if (remaining.isNegative() || remaining.isZero()) return 0;
        long seconds = remaining.getSeconds();
        long wholeDays = seconds / 86_400;
        boolean partialDay = seconds % 86_400 != 0 || remaining.getNano() != 0;
        return wholeDays + (partialDay ? 1 : 0);
    }

    public static boolean warning(long daysRemaining) {
        return daysRemaining >= 0 && daysRemaining <= WARNING_DAYS;
    }

    public static Clock systemClock() { return Clock.system(ZONE); }
}
