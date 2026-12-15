package com.example.tukumo_tyou;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!portfolio")
public class TodoCsvController {
    private static final DateTimeFormatter COMPLETED_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");
    private final TodoService todos;
    @org.springframework.beans.factory.annotation.Autowired private jakarta.servlet.http.HttpServletRequest request;
    private final AppSettingsService appSettings;

    public TodoCsvController(TodoService todos, AppSettingsService appSettings) {
        this.todos = todos;
        this.appSettings = appSettings;
    }

    @GetMapping("/api/todos.csv")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String order) {
        AppSettings settings = appSettings.load().settings();
        var query = TodoService.ListQuery.from(keyword, order, status, settings);
        StringBuilder csv = new StringBuilder("\uFEFF");
        appendRow(csv, "お務め名", "期限・頻度", "進捗状態", "完了日時", "印");
        for (Todo todo : todos.searchForExport(query,TodoService.Filters.from(request))) {
            var completedAt = todo.getCompletedAt();
            appendRow(csv, spreadsheetText(todo.getTaskName()), todo.frequencyLabel(),
                    settings.progressLabel(todo.getProgressStatus()),
                    completedAt == null ? "" : completedAt.format(COMPLETED_FORMAT),
                    todo.isPinned() ? "あり" : "なし");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("todos.csv").build().toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void appendRow(StringBuilder csv, String... columns) {
        for (int index = 0; index < columns.length; index++) {
            if (index > 0) csv.append(',');
            csv.append('"').append(columns[index].replace("\"", "\"\"")).append('"');
        }
        csv.append("\r\n");
    }

    private static String spreadsheetText(String text) {
        for (int index = 0; index < text.length();) {
            int character = text.codePointAt(index);
            if ("=+-@＝＋－＠\t\r\n".indexOf(character) >= 0) return "'" + text;
            if (!Character.isWhitespace(character) && !Character.isSpaceChar(character)
                    && !Character.isISOControl(character) && Character.getType(character) != Character.FORMAT) break;
            index += Character.charCount(character);
        }
        return text;
    }
}
