package com.example.tukumo_tyou;

import java.util.List;
import lombok.Data;

@Data
public class TodoTemplate {
    private Long templateId;
    private String templateName;
    private List<Item> items;
    public TodoTemplate() {}
    public TodoTemplate(Long templateId, String templateName, List<Item> items) {
        this.templateId = templateId; this.templateName = templateName; this.items = items;
    }
    @Data
    public static class Item {
        private String taskName;
        private boolean daily;
        public Item() {}
        public Item(String taskName, boolean daily) { this.taskName = taskName; this.daily = daily; }
    }
}
