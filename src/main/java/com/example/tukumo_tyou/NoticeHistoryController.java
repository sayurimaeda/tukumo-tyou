package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notice-history")
@Profile("!portfolio")
public class NoticeHistoryController {
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final int RETENTION_DAYS = 30;
    private final NoticeHistoryMapper history;

    public NoticeHistoryController(NoticeHistoryMapper history) {
        this.history = history;
    }

    @GetMapping
    public ResponseEntity<List<NoticeHistoryMapper.Entry>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(history.listSince(cutoff(LocalDate.now(TOKYO)), AccountScope.id()));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<Void> record(@Valid @RequestBody Delivery notice) {
        LocalDateTime occurred = LocalDateTime.now(TOKYO);
        LocalDate today = occurred.toLocalDate();
        if (!validKind(notice.kind()) || !today.equals(notice.facts().today())) {
            return ResponseEntity.badRequest().build();
        }
        LocalDate firstDay = cutoff(today);
        history.record(today, notice.kind(), occurred, notice.content(), SharedPreferences.json(notice.facts()), AccountScope.id());
        history.purgeBefore(firstDay, AccountScope.id());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/read")
    public ResponseEntity<Void> readAll() {
        history.readAll(cutoff(LocalDate.now(TOKYO)), AccountScope.id());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{date}/{kind}/read")
    public ResponseEntity<Void> read(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                     @PathVariable String kind) {
        if (!visible(date, kind)) return ResponseEntity.notFound().build();
        history.read(date, kind, AccountScope.id());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{date}/{kind}")
    public ResponseEntity<Void> delete(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                       @PathVariable String kind) {
        if (!visible(date, kind)) return ResponseEntity.notFound().build();
        history.delete(date, kind, AccountScope.id());
        return ResponseEntity.noContent().build();
    }

    private static boolean validKind(String kind) {
        return "morning".equals(kind) || "evening".equals(kind);
    }

    private static boolean visible(LocalDate date, String kind) {
        LocalDate today = LocalDate.now(TOKYO);
        return validKind(kind) && !date.isBefore(cutoff(today)) && !date.isAfter(today);
    }

    private static LocalDate cutoff(LocalDate date) {
        return date.minusDays(RETENTION_DAYS - 1);
    }

    public record Delivery(@NotBlank String kind, @NotBlank @Size(max = 2048) String content,
                           @NotNull @Valid SpeechFacts facts) {}

    public record SpeechFacts(@NotNull LocalDate today, @PositiveOrZero int total, boolean twoStep,
                              @PositiveOrZero int inProgress, @NotNull @Size(max = 5) List<@NotNull @Valid SpeechTask> tasks,
                              @NotNull List<@NotNull @Valid SpeechTask> overdue, @Valid WeatherSnapshot weather,
                              @Size(max=3) List<@NotNull @Valid ExtraNotice> noticeExtras) {
        public SpeechFacts(LocalDate today,int total,boolean twoStep,int inProgress,List<SpeechTask> tasks,List<SpeechTask> overdue,WeatherSnapshot weather){
            this(today,total,twoStep,inProgress,tasks,overdue,weather,null);
        }
        public SpeechFacts(LocalDate today, int total, boolean twoStep, int inProgress, List<SpeechTask> tasks,
                           List<SpeechTask> overdue) {
            this(today, total, twoStep, inProgress, tasks, overdue, null);
        }
    }

    public record WeatherSnapshot(@NotBlank @Size(max = 120) String region, @NotNull @Valid OpenMeteo.Day day) {}
    public record ExtraNotice(@NotBlank @Size(max=32) String label,@PositiveOrZero int count,@NotNull @Size(max=1) List<@NotNull @Valid SpeechTask> tasks) {}

    public record SpeechTask(@NotNull @Size(max = 255) String taskName, boolean daily, LocalDate dueDate,java.time.LocalDateTime startsAt,java.time.LocalDateTime endsAt) {
        public SpeechTask(String taskName,boolean daily,LocalDate dueDate){this(taskName,daily,dueDate,null,null);}
    }
}
