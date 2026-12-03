package com.example.tukumo_tyou;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TemplateMapper {
    List<TodoTemplate> findAll();
    TodoTemplate findById(Long id);
    int insert(TodoTemplate template);
    int update(TodoTemplate template);
    int delete(Long id);
    int deleteItems(Long id);
    int insertItem(@Param("templateId") Long id, @Param("item") TodoTemplate.Item item, @Param("order") int order);
}
