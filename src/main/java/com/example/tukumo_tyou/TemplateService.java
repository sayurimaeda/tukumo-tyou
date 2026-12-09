package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TemplateService {
    private final TemplateMapper mapper;
    private final TodoService todos;
    public TemplateService(TemplateMapper mapper, TodoService todos) { this.mapper = mapper; this.todos = todos; }
    public List<TodoTemplate> findAll() { return mapper.findAll(); }
    public TodoTemplate find(Long id) { return mapper.findById(id); }
    @Transactional
    public void save(TodoTemplate value) {
        if (value.getTemplateId() == null) mapper.insert(value); else mapper.update(value);
        Long id = value.getTemplateId();
        mapper.deleteItems(id);
        for (int i = 0; i < value.getItems().size(); i++) mapper.insertItem(id, value.getItems().get(i), i);
    }
    @Transactional
    public boolean saveFromForm(TodoTemplate value, String revision) {
        if (value.getTemplateId() != null) {
            Long id = mapper.lockById(value.getTemplateId(), AccountScope.id());
            if (id == null || (revision != null && !revision.equals(mapper.findById(id).editToken()))) return false;
        }
        save(value);
        return true;
    }
    @Transactional
    public void delete(Long id) { mapper.deleteItems(id); mapper.delete(id); }
    @Transactional
    public void addTodos(Long id, AppSettings settings) {
        TodoTemplate value = mapper.findById(id);
        if (value == null) return;
        for (TodoTemplate.Item item : value.getItems()) {
            Todo todo = new Todo(); todo.setTaskName(item.getTaskName()); todo.setDaily(item.isDaily());
            todo.setProgressStatus(settings.initialProgress()); todos.create(todo);
        }
    }
}
