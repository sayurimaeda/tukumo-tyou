package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TodoService {

    private final TodoMapper todoMapper;

    public TodoService(TodoMapper todoMapper) {
        this.todoMapper = todoMapper;
    }

    public List<Todo> search(String keyword, String order) {
        return search(keyword, order, null, null);
    }

    public List<Todo> search(String keyword, String order, LocalDate from, LocalDate to) {
        return todoMapper.search(keyword, order, from, to);
    }

    public Todo findById(BigInteger id) {
        return todoMapper.findById(id);
    }

    public int create(Todo todo) {
        int affectedRows = todoMapper.insert(todo);
        if (affectedRows > 0) {
            log.info("ToDo登録完了：ID={}", todo.getTodoId());
        }
        return affectedRows;
    }

    public int update(Todo todo) {
        int affectedRows = todoMapper.update(todo);
        if (affectedRows > 0) {
            log.info("ToDo編集完了：ID={}", todo.getTodoId());
        }
        return affectedRows;
    }

    public int delete(BigInteger id) {
        int affectedRows = todoMapper.moveToTrash(id);
        if (affectedRows > 0) {
            log.info("ToDoゴミ箱移動完了：ID={}", id);
        }
        return affectedRows;
    }

    public List<Todo> findTrash() { return todoMapper.findTrash(); }
    public int restore(BigInteger id) { return todoMapper.restore(id); }
    public int permanentlyDelete(BigInteger id) { return todoMapper.permanentlyDelete(id); }
    public int updateTrash(Todo todo) { return todoMapper.updateTrash(todo); }
    public int updateProgress(BigInteger id, String status) { return todoMapper.updateProgress(id, status); }
}
