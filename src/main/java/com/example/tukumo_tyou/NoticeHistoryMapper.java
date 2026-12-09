package com.example.tukumo_tyou;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface NoticeHistoryMapper {
    record Entry(LocalDate noticeDate, String kind, LocalDateTime occurredAt, String content,
                 String speechFacts, boolean readFlag) {}

    @Select("""
            SELECT notice_date, kind, occurred_at, content, speech_facts, read_flag
            FROM notice_history
            WHERE owner_id = #{ownerId} AND deleted = FALSE AND notice_date >= #{cutoff}
            ORDER BY occurred_at DESC, kind DESC
            """)
    List<Entry> listSince(@Param("cutoff") LocalDate cutoff, @Param("ownerId") long ownerId);

    @Insert("""
            INSERT INTO notice_history (owner_id, notice_date, kind, occurred_at, content, speech_facts)
            VALUES (#{ownerId}, #{date}, #{kind}, #{occurred}, #{content}, #{facts})
            ON DUPLICATE KEY UPDATE notice_date = notice_history.notice_date
            """)
    void record(@Param("date") LocalDate date, @Param("kind") String kind, @Param("occurred") LocalDateTime occurred,
                @Param("content") String content, @Param("facts") String facts, @Param("ownerId") long ownerId);

    @Update("UPDATE notice_history SET read_flag = TRUE WHERE owner_id = #{ownerId} AND notice_date >= #{cutoff} AND deleted = FALSE AND read_flag = FALSE")
    void readAll(@Param("cutoff") LocalDate cutoff, @Param("ownerId") long ownerId);

    @Update("UPDATE notice_history SET read_flag = TRUE WHERE owner_id = #{ownerId} AND notice_date = #{date} AND kind = #{kind} AND deleted = FALSE")
    void read(@Param("date") LocalDate date, @Param("kind") String kind, @Param("ownerId") long ownerId);

    @Update("""
            UPDATE notice_history SET deleted = TRUE, content = NULL, speech_facts = NULL
            WHERE owner_id = #{ownerId} AND notice_date = #{date} AND kind = #{kind} AND deleted = FALSE
            """)
    void delete(@Param("date") LocalDate date, @Param("kind") String kind, @Param("ownerId") long ownerId);

    @Delete("DELETE FROM notice_history WHERE owner_id = #{ownerId} AND notice_date < #{cutoff}")
    void purgeBefore(@Param("cutoff") LocalDate cutoff, @Param("ownerId") long ownerId);
}
