package com.example.tukumo_tyou;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class HomeController {

    private final TodoMapper todoMapper;

    public HomeController(TodoMapper todoMapper) {
        this.todoMapper = todoMapper;
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("title", "ToDo");
        return "index";
    }

    @GetMapping("/todos")
    public String todos(Model model) {
        model.addAttribute("todos", todoMapper.findAll());
        return "todos";
    }

    @GetMapping("/todos/new")
    public String createForm(Model model) {
        Todo todo = new Todo();
        todo.setDaily(false);
        todo.setProgressStatus("NOT_STARTED");
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "create";
    }

    @PostMapping("/todos/confirm")
    public String confirmCreate(@ModelAttribute Todo todo, Model model) {
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        todo.setProgressStatus("NOT_STARTED");
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", true);
        return "create";
    }

    @PostMapping("/todos/new")
    public String rewriteCreate(@ModelAttribute Todo todo, Model model) {
        if (todo.getDaily() == null) {
            todo.setDaily(false);
        }
        todo.setProgressStatus("NOT_STARTED");
        model.addAttribute("todo", todo);
        model.addAttribute("confirming", false);
        return "create";
    }
}
