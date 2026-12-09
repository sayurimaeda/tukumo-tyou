package com.example.tukumo_tyou;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TemplateMapper {
    List<TodoTemplate> findAll();
    TodoTemplate findById(Long id);
    @Select("SELECT template_id FROM todo_templates WHERE owner_id = #{ownerId} AND template_id = #{id} FOR UPDATE")
    Long lockById(@Param("id") Long id, @Param("ownerId") long ownerId);
    int insert(TodoTemplate template);
    int update(TodoTemplate template);
    int delete(Long id);
    int deleteItems(Long id);
    int insertItem(@Param("templateId") Long id, @Param("item") TodoTemplate.Item item, @Param("order") int order);
}
