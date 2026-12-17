package com.example.tukumo_tyou;

import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** System-level retention sweep. Disabled unless explicitly enabled after migration. */
@Service
public class TrashRetentionService {
    private static final int BATCH_SIZE = 500;
    private final TodoMapper mapper;
    private final Clock clock;
    private final boolean enabled;

    public TrashRetentionService(TodoMapper mapper, Clock clock,
            @Value("${app.trash-retention.enabled:false}") boolean enabled) {
        this.mapper = mapper;
        this.clock = clock;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public int purgeAtStartup() { return purgeExpired(); }

    // Hourly at minute 17 Japan time: bounded DB work, with less than one hour of expiry lag.
    @Scheduled(cron = "0 17 * * * *", zone = "Asia/Tokyo")
    @Transactional
    public int purgeOnSchedule() { return purgeExpired(); }

    @Transactional
    public int purgeExpired() {
        if (!enabled) return 0;
        LocalDateTime now = LocalDateTime.now(clock);
        int deleted = 0;
        for (Long owner : mapper.findOwnersWithExpiredTrash(now)) {
            // Same owner-first lock order used by restore/delete prevents races with user actions.
            if (owner == null || mapper.lockOwner(owner) == null) continue;
            deleted += mapper.purgeExpiredTrash(owner, now, BATCH_SIZE);
        }
        return deleted;
    }
}
