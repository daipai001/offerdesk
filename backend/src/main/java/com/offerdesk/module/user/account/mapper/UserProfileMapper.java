package com.offerdesk.module.user.account.mapper;

import com.offerdesk.module.user.account.domain.entity.UserProfileEntity;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户画像 Mapper：结构化画像 + 技能标签聚合 + 基础统计。
 */
@Mapper
public interface UserProfileMapper {

    String COLUMNS = "user_id, years_experience, highest_degree, target_cities, expected_salary, "
            + "target_families, seniority, updated_at ";

    @Select("SELECT " + COLUMNS + "FROM user_profiles WHERE user_id = #{userId} LIMIT 1")
    UserProfileEntity findByUser(@Param("userId") long userId);

    @Insert("INSERT INTO user_profiles (user_id, years_experience, highest_degree, target_cities, "
            + "expected_salary, target_families, seniority) "
            + "VALUES (#{userId}, #{yearsExperience}, #{highestDegree}, #{targetCities}, "
            + "#{expectedSalary}, #{targetFamilies}, #{seniority}) "
            + "ON DUPLICATE KEY UPDATE years_experience = #{yearsExperience}, "
            + "highest_degree = #{highestDegree}, target_cities = #{targetCities}, "
            + "expected_salary = #{expectedSalary}, target_families = #{targetFamilies}, "
            + "seniority = #{seniority}, updated_at = CURRENT_TIMESTAMP(3)")
    int upsert(UserProfileEntity profile);

    @Select("SELECT skill_tags FROM resume_items WHERE user_id = #{userId} "
            + "AND deleted_at IS NULL AND skill_tags IS NOT NULL")
    List<String> listSkillTags(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM resume_items WHERE user_id = #{userId} AND deleted_at IS NULL")
    int countResumeItems(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM applications WHERE user_id = #{userId}")
    int countApplications(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM interviews WHERE user_id = #{userId}")
    int countInterviews(@Param("userId") long userId);

    @Select("SELECT COUNT(DISTINCT application_id) FROM interviews WHERE user_id = #{userId}")
    int countInterviewedApplications(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM applications WHERE user_id = #{userId} "
            + "AND (applied_at <= #{cutoff} OR current_status IN "
            + "('ACCEPTED','DECLINED','REJECTED','WITHDRAWN'))")
    int countMaturedApplications(@Param("userId") long userId, @Param("cutoff") LocalDateTime cutoff);

    @Select("SELECT COUNT(DISTINCT a.id) FROM applications a WHERE a.user_id = #{userId} "
            + "AND (a.applied_at <= #{cutoff} OR a.current_status IN "
            + "('ACCEPTED','DECLINED','REJECTED','WITHDRAWN')) "
            + "AND EXISTS (SELECT 1 FROM interviews i WHERE i.application_id = a.id "
            + "AND i.user_id = a.user_id)")
    int countMaturedInterviewedApplications(@Param("userId") long userId,
            @Param("cutoff") LocalDateTime cutoff);

    @Select("SELECT COUNT(*) FROM applications a WHERE a.user_id = #{userId} "
            + "AND (a.applied_at <= #{cutoff} OR a.current_status IN "
            + "('ACCEPTED','DECLINED','REJECTED','WITHDRAWN')) "
            + "AND a.current_status IN ('OFFER','ACCEPTED','DECLINED')")
    int countMaturedOffers(@Param("userId") long userId, @Param("cutoff") LocalDateTime cutoff);

    @Select("SELECT current_status AS status, COUNT(*) AS count FROM applications "
            + "WHERE user_id = #{userId} GROUP BY current_status")
    List<Map<String, Object>> countByStatus(@Param("userId") long userId);

    /** 行为偏好：投递最多的岗位族，用于画像未填目标岗位族时的缺省偏好。 */
    @Select("SELECT j.job_family AS family, COUNT(*) AS count FROM applications a "
            + "JOIN jobs j ON j.id = a.job_id AND j.user_id = a.user_id "
            + "WHERE a.user_id = #{userId} AND j.job_family IS NOT NULL "
            + "GROUP BY j.job_family ORDER BY count DESC, j.job_family ASC LIMIT 5")
    List<Map<String, Object>> topAppliedFamilies(@Param("userId") long userId);
}
