package com.offerdesk.module.admin.auth.mapper;

import com.offerdesk.module.admin.auth.domain.entity.AdminSessionEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 管理端会话读写（admin_sessions，表结构见 schema-v1.9-admin.sql）。
 *
 * <p>refresh 轮换用「带上旧哈希的 UPDATE」实现：并发重放同一 refresh 时只有一个能成功，
 * 其余按 401 处理，避免令牌被复制后长期可用。
 */
@Mapper
public interface AdminSessionMapper {

    String COLUMNS = "id, admin_id, refresh_token_hash, created_at, expires_at, revoked_at, ip";

    @Insert("INSERT INTO admin_sessions (admin_id, refresh_token_hash, expires_at, ip) "
            + "VALUES (#{adminId}, #{refreshHash}, #{expiresAt}, #{ip})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(AdminSessionEntity session);

    @Select("SELECT " + COLUMNS + " FROM admin_sessions WHERE refresh_token_hash = #{refreshHash}")
    AdminSessionEntity findByRefreshHash(@Param("refreshHash") String refreshHash);

    /** 会话是否仍可用：未吊销且未过期。拦截器每个请求查一次（主键查询）。 */
    @Select("SELECT COUNT(*) FROM admin_sessions WHERE id = #{id} "
            + "AND revoked_at IS NULL AND expires_at > #{now}")
    int countActive(@Param("id") long id, @Param("now") LocalDateTime now);

    @Update("UPDATE admin_sessions SET refresh_token_hash = #{newHash} "
            + "WHERE id = #{id} AND refresh_token_hash = #{oldHash} AND revoked_at IS NULL "
            + "AND expires_at > #{usedAt}")
    int rotateRefresh(@Param("id") long id, @Param("oldHash") String oldHash,
            @Param("newHash") String newHash, @Param("usedAt") LocalDateTime usedAt);

    @Update("UPDATE admin_sessions SET revoked_at = #{at} WHERE id = #{id} AND revoked_at IS NULL")
    int revoke(@Param("id") long id, @Param("at") LocalDateTime at);

    /** 吊销某个管理员的全部会话：禁用账号、重置口令、删除账号时调用。 */
    @Update("UPDATE admin_sessions SET revoked_at = #{at} "
            + "WHERE admin_id = #{adminId} AND revoked_at IS NULL")
    int revokeAll(@Param("adminId") long adminId, @Param("at") LocalDateTime at);

    /** 保留策略清理：删除已过期一天的会话行。 */
    @Delete("DELETE FROM admin_sessions WHERE expires_at < #{before}")
    int deleteExpired(@Param("before") LocalDateTime before);
}
