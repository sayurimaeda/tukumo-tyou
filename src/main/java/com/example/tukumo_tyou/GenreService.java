package com.example.tukumo_tyou;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GenreService {
    public record Genre(String id, String name, String color) {}
    public record Impact(int tasks, int templates) {}
    private final JdbcTemplate jdbc;
    private final TodoMapper todos;

    GenreService(JdbcTemplate jdbc, TodoMapper todos) { this.jdbc = jdbc; this.todos = todos; }

    public Map<String,Genre> list() {
        Map<String,Genre> result = new LinkedHashMap<>();
        jdbc.query("SELECT genre_id,name,color FROM user_genres WHERE owner_id=? ORDER BY name", rs -> {
            String id = rs.getString(1);
            result.put(id, new Genre(id,rs.getString(2),rs.getString(3)));
        }, AccountScope.id());
        return result;
    }

    public String owned(String id) {
        if (id == null || id.isBlank()) return null;
        if (!Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM user_genres WHERE owner_id=? AND genre_id=?)",
                Boolean.class,AccountScope.id(),id))) throw new IllegalArgumentException("ジャンルを選び直してください。");
        return id;
    }

    public static void validate(String name, String color) {
        if (name == null || name.isBlank() || name.length()>60 || name.chars().anyMatch(Character::isISOControl)
                || color != null && !color.matches("#[0-9a-fA-F]{6}"))
            throw new IllegalArgumentException("ジャンル名は1〜60文字で、識別色は色見本から指定してください。");
    }

    @Transactional
    public String save(String id, String name, String color) {
        long owner = AccountScope.id();
        todos.lockOwner(owner);
        validate(name,color);
        String key = owned(id);
        if (key == null) {
            key = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO user_genres(genre_id,owner_id,name,color) VALUES (?,?,?,?)",key,owner,name.strip(),color);
        } else jdbc.update("UPDATE user_genres SET name=?,color=? WHERE owner_id=? AND genre_id=?",name.strip(),color,owner,key);
        return key;
    }

    public Map<String,Impact> impacts() {
        var counts = new HashMap<String,Impact>();
        jdbc.query("""
            SELECT g.genre_id,
                (SELECT COUNT(*) FROM todos t WHERE t.owner_id=g.owner_id AND t.genre_id=g.genre_id),
                (SELECT COUNT(*) FROM todo_templates t WHERE t.owner_id=g.owner_id AND t.genre_id=g.genre_id)
            FROM user_genres g WHERE g.owner_id=?
            """, rs -> { counts.put(rs.getString(1),new Impact(rs.getInt(2),rs.getInt(3))); },AccountScope.id());
        return counts;
    }

    @Transactional
    public void unlink(String id, Impact confirmed) {
        long owner = AccountScope.id();
        todos.lockOwner(owner);
        if (owned(id)==null || !confirmed.equals(impacts().get(id)))
            throw new IllegalArgumentException("関連件数が変わりました。もう一度確認してください。");
        jdbc.update("UPDATE todos SET genre_id=NULL,change_version=change_version+1 WHERE owner_id=? AND genre_id=?",owner,id);
        jdbc.update("UPDATE todo_templates SET genre_id=NULL WHERE owner_id=? AND genre_id=?",owner,id);
        jdbc.update("DELETE FROM user_genres WHERE owner_id=? AND genre_id=?",owner,id);
    }
}
