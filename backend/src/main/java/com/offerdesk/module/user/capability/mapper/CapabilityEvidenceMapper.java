package com.offerdesk.module.user.capability.mapper;

import com.offerdesk.module.user.capability.domain.entity.UserCapabilityEvidenceEntity;
import com.offerdesk.module.user.capability.domain.entity.UserCapabilityOverrideEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 用户能力证据快照与人工修正。 */
@Mapper
public interface CapabilityEvidenceMapper {

    @Select("SELECT fingerprint FROM user_capability_snapshots WHERE user_id = #{userId} LIMIT 1")
    String findFingerprint(@Param("userId") long userId);

    @Insert("INSERT INTO user_capability_snapshots (user_id, resume_id, fingerprint) "
            + "VALUES (#{userId}, #{resumeId,jdbcType=BIGINT}, #{fingerprint}) "
            + "ON DUPLICATE KEY UPDATE resume_id = VALUES(resume_id), fingerprint = VALUES(fingerprint), "
            + "updated_at = CURRENT_TIMESTAMP(3)")
    int upsertSnapshot(@Param("userId") long userId, @Param("resumeId") Long resumeId,
            @Param("fingerprint") String fingerprint);

    @Delete("DELETE FROM user_capability_evidence WHERE user_id = #{userId}")
    int deleteEvidence(@Param("userId") long userId);

    @Insert("INSERT INTO user_capability_evidence (user_id, capability_id, evidence_level, confidence, "
            + "evidence_count, sources, last_used_at, source_fingerprint) VALUES (#{userId}, "
            + "#{capabilityId}, #{evidenceLevel}, #{confidence}, #{evidenceCount}, "
            + "#{sources,jdbcType=VARCHAR}, #{lastUsedAt,jdbcType=TIMESTAMP}, #{sourceFingerprint})")
    int insertEvidence(UserCapabilityEvidenceEntity evidence);

    @Select("SELECT e.id, e.user_id, e.capability_id, c.code, c.name, e.evidence_level, "
            + "e.confidence, e.evidence_count, e.sources, e.last_used_at, e.source_fingerprint "
            + "FROM user_capability_evidence e "
            + "JOIN capability_taxonomy c ON c.id = e.capability_id "
            + "WHERE e.user_id = #{userId} AND c.enabled = 1 ORDER BY e.confidence DESC, c.name ASC")
    List<UserCapabilityEvidenceEntity> listEvidence(@Param("userId") long userId);

    @Select("SELECT o.id, o.user_id, o.capability_id, c.code, c.name, o.action, o.note, o.updated_at "
            + "FROM user_capability_overrides o "
            + "JOIN capability_taxonomy c ON c.id = o.capability_id "
            + "WHERE o.user_id = #{userId} ORDER BY o.updated_at DESC")
    List<UserCapabilityOverrideEntity> listOverrides(@Param("userId") long userId);

    @Insert("INSERT INTO user_capability_overrides (user_id, capability_id, action, note) "
            + "VALUES (#{userId}, #{capabilityId}, #{action}, #{note,jdbcType=VARCHAR}) "
            + "ON DUPLICATE KEY UPDATE action = VALUES(action), note = VALUES(note), "
            + "updated_at = CURRENT_TIMESTAMP(3)")
    int upsertOverride(UserCapabilityOverrideEntity override);

    @Delete("DELETE FROM user_capability_overrides WHERE user_id = #{userId} "
            + "AND capability_id = #{capabilityId}")
    int deleteOverride(@Param("userId") long userId, @Param("capabilityId") long capabilityId);
}
