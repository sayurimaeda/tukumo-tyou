package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class TrashRetentionServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T00:00:00Z"), ZoneId.of("Asia/Tokyo"));

    @Test void remainsFailClosedWithoutExplicitEnablement() {
        TodoMapper mapper = mock(TodoMapper.class);
        TrashRetentionService service = new TrashRetentionService(mapper, CLOCK, false);
        assertEquals(0, service.purgeExpired());
        verifyNoInteractions(mapper);
    }

    @Test void locksEachOwnerBeforeDeletingOnlyExpiredTrash() {
        TodoMapper mapper = mock(TodoMapper.class);
        LocalDateTime now = LocalDateTime.now(CLOCK);
        when(mapper.findOwnersWithExpiredTrash(now)).thenReturn(List.of(21L, 42L));
        when(mapper.lockOwner(21L)).thenReturn(21L);
        when(mapper.lockOwner(42L)).thenReturn(42L);
        when(mapper.purgeExpiredTrash(21L, now, 500)).thenReturn(2);
        when(mapper.purgeExpiredTrash(42L, now, 500)).thenReturn(1);

        TrashRetentionService service = new TrashRetentionService(mapper, CLOCK, true);
        assertEquals(3, service.purgeExpired());
        var inOrder = inOrder(mapper);
        inOrder.verify(mapper).lockOwner(21L);
        inOrder.verify(mapper).purgeExpiredTrash(21L, now, 500);
        inOrder.verify(mapper).lockOwner(42L);
        inOrder.verify(mapper).purgeExpiredTrash(42L, now, 500);
    }

    @Test void leavesRowsUntouchedWhenOwnerWasRemovedAndPropagatesDeleteFailure() {
        TodoMapper missingOwner = mock(TodoMapper.class);
        LocalDateTime now = LocalDateTime.now(CLOCK);
        when(missingOwner.findOwnersWithExpiredTrash(now)).thenReturn(List.of(7L));
        when(missingOwner.lockOwner(7L)).thenReturn(null);
        assertEquals(0, new TrashRetentionService(missingOwner, CLOCK, true).purgeExpired());
        verify(missingOwner, never()).purgeExpiredTrash(anyLong(), any(), anyInt());

        TodoMapper failing = mock(TodoMapper.class);
        when(failing.findOwnersWithExpiredTrash(now)).thenReturn(List.of(7L));
        when(failing.lockOwner(7L)).thenReturn(7L);
        when(failing.purgeExpiredTrash(7L, now, 500)).thenThrow(new IllegalStateException("database failure"));
        assertThrows(IllegalStateException.class, () -> new TrashRetentionService(failing, CLOCK, true).purgeExpired());
    }
}
