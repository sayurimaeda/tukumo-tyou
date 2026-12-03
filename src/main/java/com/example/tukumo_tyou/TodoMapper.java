package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TodoMapper {

    List<Todo> findAll();

    List<Todo> search(@Param("keyword") String keyword,
                      @Param("order") String order,
                      @Param("from") LocalDate from,
                      @Param("to") LocalDate to);

    Todo findById(BigInteger id);

    int insert(Todo todo);

    int update(Todo todo);

    int moveToTrash(BigInteger id);

    List<Todo> findTrash();

    int restore(BigInteger id);

    int permanentlyDelete(BigInteger id);

    int updateTrash(Todo todo);

    int updateProgress(@Param("id") BigInteger id, @Param("status") String status);
}
