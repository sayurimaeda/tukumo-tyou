package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TodoMapper {

    List<Todo> findAll();

    List<Todo> search(@Param("keyword") String keyword, @Param("order") String order);

    Todo findById(BigInteger id);

    int insert(Todo todo);

    int update(Todo todo);

    int moveToTrash(BigInteger id);
}
