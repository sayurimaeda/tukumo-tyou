package com.example.tukumo_tyou;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TodoMapper {
    @Select("SELECT COUNT(*) FROM todos WHERE owner_id=#{owner}")
    long countForBackup(long owner);
    @Select("SELECT user_id FROM app_users WHERE user_id=#{owner} FOR UPDATE")
    Long lockOwner(long owner);
    @org.apache.ibatis.annotations.Update("""
        UPDATE todos SET progress_status=#{status},due_date=#{due},completed_at=#{completed},pinned=#{pinned},change_version=change_version+1
        WHERE owner_id=#{owner} AND todo_id=#{id}
        """)
    int restoreState(@Param("id") BigInteger id,@Param("owner") long owner,@Param("status") String status,
        @Param("due") Object due,@Param("completed") Object completed,@Param("pinned") Object pinned);

    @org.apache.ibatis.annotations.Update("""
        UPDATE todos SET completed_at=#{completed},pinned=#{pinned},created_at=COALESCE(#{created},created_at),deleted_at=#{deleted},trash_expires_at=#{trashExpires},change_version=change_version+1
        WHERE owner_id=#{owner} AND todo_id=#{id}
        """)
    int restoreMetadata(@Param("id") BigInteger id,@Param("owner") long owner,@Param("completed") java.time.LocalDateTime completed,
        @Param("pinned") boolean pinned,@Param("created") java.time.LocalDateTime created,@Param("deleted") java.time.LocalDateTime deleted,
        @Param("trashExpires") java.time.LocalDateTime trashExpires);

    List<Todo> findAll();

    List<Todo> search(@Param("keyword") String keyword,
                      @Param("order") String order,
                      @Param("from") LocalDate from,
                      @Param("to") LocalDate to);

    List<Todo> searchList(@Param("keyword") String keyword, @Param("order") String order,
                          @Param("status") String status, @Param("today") LocalDate today,
                          @Param("filters") TodoService.Filters filters, @Param("offset") Integer offset, @Param("limit") Integer limit);
    long countPage(@Param("keyword") String keyword, @Param("status") String status,
                   @Param("today") LocalDate today, @Param("filters") TodoService.Filters filters);

    Todo findById(BigInteger id);

    @Select("""
            SELECT todo_id, task_name, scheduled_date, due_date, is_daily AS daily, progress_status,
                   deleted_at, created_at, updated_at, completed_at, pinned, detail_memo, change_version, starts_at, ends_at, genre_id, work_end
            FROM todos WHERE owner_id = #{ownerId} AND todo_id = #{id} FOR UPDATE
            """)
    Todo lockById(@Param("id") BigInteger id, @Param("ownerId") long ownerId);

    int insert(Todo todo);

    int update(@Param("todo") Todo todo, @Param("completedAt") java.time.LocalDateTime completedAt);

    int setPinned(@Param("id") BigInteger id, @Param("pinned") boolean pinned);

    int moveToTrash(@Param("id") BigInteger id, @Param("deletedAt") java.time.LocalDateTime deletedAt,
                    @Param("expiresAt") java.time.LocalDateTime expiresAt);

    List<Todo> findTrash();

    int restore(@Param("id") BigInteger id, @Param("now") java.time.LocalDateTime now);

    int permanentlyDelete(BigInteger id);

    int updateTrash(@Param("todo") Todo todo, @Param("completedAt") java.time.LocalDateTime completedAt);

    int updateProgress(@Param("id") BigInteger id, @Param("status") String status,
                       @Param("completedAt") java.time.LocalDateTime completedAt);

    @Select("SELECT DISTINCT owner_id FROM todos WHERE deleted_at IS NOT NULL AND trash_expires_at IS NOT NULL AND trash_expires_at <= #{now} ORDER BY owner_id")
    List<Long> findOwnersWithExpiredTrash(@Param("now") java.time.LocalDateTime now);

    @org.apache.ibatis.annotations.Delete("DELETE FROM todos WHERE owner_id=#{owner} AND deleted_at IS NOT NULL AND trash_expires_at IS NOT NULL AND trash_expires_at <= #{now} ORDER BY trash_expires_at LIMIT #{limit}")
    int purgeExpiredTrash(@Param("owner") long owner, @Param("now") java.time.LocalDateTime now, @Param("limit") int limit);
}
