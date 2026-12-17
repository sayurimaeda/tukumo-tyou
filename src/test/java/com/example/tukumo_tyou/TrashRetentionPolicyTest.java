package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class TrashRetentionPolicyTest {
    @Test void usesExactThirtyDayMoveTimeAcrossCalendarBoundaries() {
        assertEquals(LocalDateTime.of(2024, 3, 2, 9, 30),
                TrashRetentionPolicy.expiresAt(LocalDateTime.of(2024, 2, 1, 9, 30)));
        assertEquals(LocalDateTime.of(2025, 1, 30, 23, 59),
                TrashRetentionPolicy.expiresAt(LocalDateTime.of(2024, 12, 31, 23, 59)));
        assertEquals(LocalDateTime.of(2025, 3, 1, 12, 0),
                TrashRetentionPolicy.expiresAt(LocalDateTime.of(2025, 1, 30, 12, 0)));
        assertNull(TrashRetentionPolicy.expiresAt(null));
    }

    @Test void reportsRemainingDaysAtEveryExpiryBoundary() {
        LocalDateTime movedAt = LocalDateTime.of(2026, 4, 1, 10, 0);
        LocalDateTime expiry = TrashRetentionPolicy.expiresAt(movedAt);
        assertEquals(30, TrashRetentionPolicy.daysRemaining(movedAt, expiry));
        assertEquals(3, TrashRetentionPolicy.daysRemaining(movedAt.plusDays(27), expiry));
        assertEquals(1, TrashRetentionPolicy.daysRemaining(movedAt.plusDays(29), expiry));
        assertEquals(1, TrashRetentionPolicy.daysRemaining(expiry.minusNanos(1), expiry));
        assertEquals(0, TrashRetentionPolicy.daysRemaining(expiry, expiry));
        assertEquals(0, TrashRetentionPolicy.daysRemaining(expiry.plusDays(1), expiry));
        assertEquals(-1, TrashRetentionPolicy.daysRemaining(movedAt, null));
    }

    @Test void warningIsAccessibleAtThreeDaysOrLessAndUnknownExpiryIsNotWarning() {
        assertFalse(TrashRetentionPolicy.warning(4));
        assertTrue(TrashRetentionPolicy.warning(3));
        assertTrue(TrashRetentionPolicy.warning(1));
        assertTrue(TrashRetentionPolicy.warning(0));
        assertFalse(TrashRetentionPolicy.warning(-1));
    }
}
