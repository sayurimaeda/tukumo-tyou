package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TemplateSuggestions {
    private final JdbcTemplate jdbc;
    private final TodoMapper todos;
    private final TemplateService templates;
    private final AppSettingsMapper settings;
    private final TransactionTemplate transaction;
    private final boolean available;

    TemplateSuggestions(JdbcTemplate jdbc, TodoMapper todos, TemplateService templates, AppSettingsMapper settings,
                        TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.todos = todos;
        this.templates = templates;
        this.settings = settings;
        this.transaction = transaction;
        this.available = schemaAvailable(jdbc);
    }

    static boolean schemaAvailable(JdbcTemplate jdbc) {
        try {
            return Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM information_schema.tables
                    WHERE table_schema=DATABASE() AND table_name='template_suggestion_state')
                    """, Boolean.class));
        } catch (org.springframework.dao.DataAccessException unavailable) {
            return false;
        }
    }

    public boolean available() { return available; }

    private boolean enabled(long owner) {
        var row = settings.lockShared(owner);
        return row == null || row.preferencesJson() == null
                || SharedPreferences.parse(row.preferencesJson()).templateSuggestions();
    }

    private String key(Todo todo) {
        String name = todo.getTaskName().strip();
        return todo.getGenreId()==null ? name : todo.getGenreId() + "\0" + name;
    }

    @Transactional
    public Todo pending() {
        if (!available) return null;
        long owner = AccountScope.id();
        if (!enabled(owner)) return null;
        var ids = jdbc.query("""
                SELECT t.todo_id FROM template_suggestion_state s
                JOIN todos t ON t.owner_id=s.owner_id AND t.todo_id=s.offered_todo_id
                WHERE s.owner_id=? AND NOT s.muted AND t.deleted_at IS NULL
                AND s.name_hash=UNHEX(SHA2(CONCAT(IFNULL(CONCAT(t.genre_id,CHAR(0)),''),TRIM(t.task_name)),256))
                AND NOT EXISTS (SELECT 1 FROM todo_templates h JOIN todo_template_items i USING(template_id)
                     WHERE h.owner_id=s.owner_id AND h.genre_id <=> t.genre_id AND BINARY TRIM(i.task_name)=BINARY TRIM(t.task_name))
                ORDER BY t.todo_id DESC LIMIT 1
                """,(rs,n)->new BigInteger(rs.getString(1)),owner);
        return ids.isEmpty() ? null : todos.findById(ids.getFirst());
    }

    private boolean alreadySaved(long owner, Todo todo) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM todo_templates t
                LEFT JOIN todo_template_items i ON i.template_id=t.template_id
                WHERE t.owner_id=? AND t.genre_id <=> ? AND BINARY TRIM(i.task_name)=BINARY ?)
                """, Boolean.class, owner, todo.getGenreId(), todo.getTaskName().strip()));
    }

    // Invoked only after a successful interactive registration, outside the task write transaction.
    public boolean registered(Todo todo) {
        if (!available || todo.getTodoId() == null) return false;
        try {
            return Boolean.TRUE.equals(transaction.execute(status -> {
                long owner = AccountScope.id();
                todos.lockOwner(owner);
                boolean show = enabled(owner);
                String name = key(todo);
                jdbc.update("""
                        INSERT INTO template_suggestion_state(owner_id,name_hash,registrations)
                        VALUES (?,UNHEX(SHA2(?,256)),1)
                        ON DUPLICATE KEY UPDATE registrations=registrations+1
                        """, owner, name);
                boolean due = Boolean.TRUE.equals(jdbc.queryForObject("""
                        SELECT NOT muted AND MOD(registrations,2)=0 FROM template_suggestion_state
                        WHERE owner_id=? AND name_hash=UNHEX(SHA2(?,256))
                        """, Boolean.class, owner, name));
                if (!show || !due || alreadySaved(owner, todo)) return false;
                jdbc.update("""
                        UPDATE template_suggestion_state SET offered_todo_id=?
                        WHERE owner_id=? AND name_hash=UNHEX(SHA2(?,256))
                        """, todo.getTodoId(), owner, name);
                return true;
            }));
        } catch (RuntimeException unavailable) {
            // Do not turn an already committed registration into a failed request or invite a retry.
            org.slf4j.LoggerFactory.getLogger(TemplateSuggestions.class).warn("雛形の自動提案を見送りました。");
            return false;
        }
    }

    @Transactional
    public String respond(BigInteger id, String decision, String templateName) {
        String stale = "この提案は終了しました。お務めは登録済みです。";
        if (!available || !List.of("save", "later", "mute").contains(decision)) return stale;
        long owner = AccountScope.id();
        todos.lockOwner(owner);
        if (!enabled(owner)) return stale;
        Todo todo = todos.lockById(id, owner);
        if (todo == null || todo.getDeletedAt() != null) return stale;
        String name = todo.getTaskName().strip();
        String title = templateName.strip();
        if ("save".equals(decision) && (title.isEmpty() || title.length() > 100)) {
            return "雛形名は1〜100文字で指定してください。お務めは登録済みです。";
        }
        int consumed = jdbc.update("""
                UPDATE template_suggestion_state SET offered_todo_id=NULL, muted=?
                WHERE owner_id=? AND name_hash=UNHEX(SHA2(?,256)) AND offered_todo_id=? AND NOT muted
                """, "mute".equals(decision), owner, key(todo), id);
        if (consumed != 1) return stale;
        if ("mute".equals(decision)) return "このお務め名の提案を停止しました。";
        if ("later".equals(decision)) return "今回は雛形に登録しませんでした。";
        if (alreadySaved(owner, todo)) {
            return "同じ雛形があるため追加しませんでした。";
        }
        var template = new TodoTemplate(null, title,
                List.of(new TodoTemplate.Item(name, Boolean.TRUE.equals(todo.getDaily()))));
        template.setGenreId(todo.getGenreId());
        template.setDetailMemo(todo.getDetailMemo());
        templates.save(template);
        return "雛形に登録しました。";
    }
}
