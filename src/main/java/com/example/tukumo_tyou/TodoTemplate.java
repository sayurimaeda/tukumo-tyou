package com.example.tukumo_tyou;

import java.util.List;
import lombok.Data;

@Data
public class TodoTemplate {
    private Long templateId;
    private String templateName;
    private String genreId;
    private String detailMemo;
    private Integer standardDays;
    private String dayMethod;
    private List<Item> items;
    public TodoTemplate() {}
    public TodoTemplate(Long templateId, String templateName, List<Item> items) {
        this.templateId = templateId; this.templateName = templateName; this.items = items;
    }

    public String editToken() {
        var values = new java.util.ArrayList<Object>();
        values.add(templateId);
        values.add(templateName);
        java.util.Collections.addAll(values,genreId,detailMemo,standardDays,dayMethod);
        for (Item item : items) {
            values.add(item.getTaskName());
            values.add(item.isDaily());
        }
        return EditToken.from(values.toArray());
    }
    @Data
    public static class Item {
        private String taskName;
        private boolean daily;
        public Item() {}
        public Item(String taskName, boolean daily) { this.taskName = taskName; this.daily = daily; }
    }
}
