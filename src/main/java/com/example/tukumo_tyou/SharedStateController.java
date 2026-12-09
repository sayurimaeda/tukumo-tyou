package com.example.tukumo_tyou;

import com.example.tukumo_tyou.AppSettingsService.SharedView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SharedStateController {
    private final AppSettingsService settings;
    private final SharedPageState pages;

    public SharedStateController(AppSettingsService settings, SharedPageState pages) {
        this.settings = settings;
        this.pages = pages;
    }

    @GetMapping("/api/shared-state")
    ResponseEntity<Snapshot> sharedState(@RequestParam(defaultValue = "") String scope) {
        SharedView view = settings.sharedView(settings.load());
        if (!view.available()) return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        String version = pages.version(scope);
        if (version == null) return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Snapshot(view, version, Long.toString(AccountScope.id())));
    }

    record Snapshot(SharedView settings, String pageVersion, String accountScope) {}
}

@Service
class SharedPageState {
    private final SharedPageMapper mapper;

    SharedPageState(SharedPageMapper mapper) { this.mapper = mapper; }

    String scope(String path) {
        return switch (path) {
            case "/", "/todos", "/calendar", "/progress", "/trash" -> "todos";
            case "/templates" -> "templates";
            default -> "";
        };
    }

    String version(String scope) {
        try {
            return switch (scope) {
                case "todos" -> mapper.todosVersion(AccountScope.id());
                case "templates" -> mapper.templatesVersion(AccountScope.id());
                default -> "";
            };
        } catch (DataAccessException e) {
            return null;
        }
    }
}

@Mapper
interface SharedPageMapper {
    @Select("""
            SELECT CONCAT(COUNT(*), ':', COALESCE(SUM(CRC32(JSON_ARRAY(todo_id, task_name, scheduled_date,
                due_date, is_daily, progress_status, completed_at, deleted_at, updated_at, pinned))), 0))
            FROM todos WHERE owner_id = #{ownerId}
            """)
    String todosVersion(long ownerId);

    @Select("""
            SELECT CONCAT(
                (SELECT CONCAT(COUNT(*), ':', COALESCE(SUM(CRC32(JSON_ARRAY(template_id, template_name))), 0))
                 FROM todo_templates WHERE owner_id = #{ownerId}), ':',
                (SELECT CONCAT(COUNT(*), ':', COALESCE(SUM(CRC32(JSON_ARRAY(i.template_id, i.task_name, i.is_daily, i.sort_order))), 0))
                 FROM todo_template_items i JOIN todo_templates t ON t.template_id = i.template_id WHERE t.owner_id = #{ownerId}))
            """)
    String templatesVersion(long ownerId);
}
