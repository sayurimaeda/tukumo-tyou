package com.example.tukumo_tyou;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TemplateService {
    @org.springframework.beans.factory.annotation.Autowired private GenreService genres;
    @org.springframework.beans.factory.annotation.Autowired private ConstructionWorkspace workspace;
    @org.springframework.beans.factory.annotation.Autowired private WorkPeriod periods;
    @org.springframework.beans.factory.annotation.Autowired private TodoMapper taskMapper;
    private final TemplateMapper mapper;
    private final TodoService todos;
    public TemplateService(TemplateMapper mapper, TodoService todos) { this.mapper = mapper; this.todos = todos; }
    public List<TodoTemplate> findAll() { return mapper.findAll(); }
    public TodoTemplate find(Long id) { return mapper.findById(id); }
    @Transactional
    public void save(TodoTemplate value) {
        taskMapper.lockOwner(AccountScope.id());
        value.setGenreId(genres.owned(value.getGenreId()));
        WorkPeriod.validate(value.getStandardDays(),value.getDayMethod(),value.getDetailMemo());
        if (value.getTemplateId() == null) mapper.insert(value); else mapper.update(value);
        Long id = value.getTemplateId();
        mapper.deleteItems(id);
        for (int i = 0; i < value.getItems().size(); i++) mapper.insertItem(id, value.getItems().get(i), i);
    }
    @Transactional
    public boolean saveFromForm(TodoTemplate value, String revision) {
        taskMapper.lockOwner(AccountScope.id());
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
        addTodos(id,settings,new Addition(null,null,null,null,null,null,false));
    }

    public record Addition(java.time.LocalDate start, Integer days, java.time.LocalDate workEnd,
                           java.time.LocalDate dueDate, String site, String memo, Boolean acceptEnd) {}

    @Transactional
    public void addTodos(Long id, AppSettings settings, Addition input) {
        TodoTemplate value = mapper.findById(id);
        if (value == null) throw new IllegalArgumentException("雛形が見つかりません。");
        Integer days = input.days()==null ? value.getStandardDays() : input.days();
        WorkPeriod.validate(days,value.getDayMethod(),input.memo());
        var end = input.workEnd();
        if (input.start()!=null && days!=null) {
            var computed = periods.calculate(input.start(),days,value.getDayMethod(),settings).end();
            if (end!=null && !end.equals(computed) && !Boolean.TRUE.equals(input.acceptEnd()))
                throw new IllegalArgumentException("計算上の終了日は"+computed+"です。手入力の終了日を使う場合は確認欄に印を付けてください。");
            if (end==null) end=computed;
        }
        if (end!=null && (input.start()==null || end.isBefore(input.start())))
            throw new IllegalArgumentException("開始日と終了日の順序を確認してください。");
        taskMapper.lockOwner(AccountScope.id());
        if (mapper.lockById(id,AccountScope.id())==null || !mapper.findById(id).editToken().equals(value.editToken()))
            throw new IllegalArgumentException("雛形が変更されました。開き直してください。");
        for (TodoTemplate.Item item : value.getItems()) {
            Todo todo = new Todo(); todo.setTaskName(item.getTaskName()); todo.setDaily(item.isDaily());
            todo.setGenreId(value.getGenreId());
            todo.setDetailMemo(input.memo()==null ? value.getDetailMemo() : input.memo());
            todo.setScheduledDate(input.start());
            todo.setWorkEnd(end);
            todo.setDueDate(input.dueDate());
            todo.setProgressStatus(settings.initialProgress());
            todos.create(todo);
            if (input.site()!=null && !input.site().isBlank()) {
                workspace.change(workspace.load().revision(),"assign",input.site(),null,null,null,false,
                        todo.getTodoId().toString(),null,null,null);
            }
        }
    }
}
