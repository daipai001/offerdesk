package com.offerdesk.module.user.resume.mapper;

import com.offerdesk.module.user.resume.domain.entity.ResumeImportEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 简历导入工单 Mapper。
 */
@Mapper
public interface ResumeImportMapper {

    String COLUMNS = "id, user_id, resume_id, original_name, mime_type, file_size, checksum, storage_key, "
            + "raw_text_key, agreement_version, status, progress, parsed_snapshot, parse_engine, error_code, "
            + "confirmed_version_id, expires_at, created_at, confirmed_at ";

    @Insert("INSERT INTO resume_imports (user_id, resume_id, original_name, mime_type, file_size, checksum, "
            + "storage_key, agreement_version, status, progress, parsed_snapshot, parse_engine, expires_at) "
            + "VALUES (#{userId}, #{resumeId}, #{originalName}, #{mimeType}, #{fileSize}, #{checksum}, "
            + "#{storageKey}, #{agreementVersion}, #{status}, #{progress}, #{parsedSnapshot}, #{parseEngine}, "
            + "#{expiresAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ResumeImportEntity entity);

    @Select("SELECT " + COLUMNS + "FROM resume_imports WHERE id = #{id} AND user_id = #{userId} "
            + "AND deleted_at IS NULL LIMIT 1")
    ResumeImportEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Update("UPDATE resume_imports SET status = 'CONFIRMED', progress = 100, "
            + "confirmed_version_id = #{versionId}, confirmed_at = #{confirmedAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND user_id = #{userId} "
            + "AND status = 'REVIEW_REQUIRED'")
    int confirm(@Param("userId") long userId, @Param("id") long id,
            @Param("versionId") long versionId, @Param("confirmedAt") LocalDateTime confirmedAt);

    /** 找出已过期但仍保留原文文件或解析快照的简历导入记录；已确认导入也要回收。 */
    @Select("SELECT id, user_id, status, storage_key, expires_at FROM resume_imports "
            + "WHERE expires_at IS NOT NULL AND expires_at <= #{now} AND status <> 'EXPIRED' "
            + "AND (storage_key <> '' OR parsed_snapshot IS NOT NULL) ORDER BY id LIMIT #{limit}")
    List<ResumeImportEntity> listExpired(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Update("UPDATE resume_imports SET status = 'EXPIRED', storage_key = '', parsed_snapshot = NULL, "
            + "raw_text_key = NULL, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND status <> 'EXPIRED'")
    int markExpired(@Param("id") long id);

    /** 已确认导入也要清掉原文件和解析快照，但保留 CONFIRMED 状态供历史追溯。 */
    @Update("UPDATE resume_imports SET storage_key = '', parsed_snapshot = NULL, raw_text_key = NULL, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND status = 'CONFIRMED'")
    int clearConfirmedFile(@Param("id") long id);
}
