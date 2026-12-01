package com.offerdesk.module.user.career.mapper;

import com.offerdesk.module.user.capability.domain.entity.CapabilityAliasEntity;
import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.career.domain.entity.CareerCapabilityStatRow;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.domain.entity.CareerTitleClusterEntity;
import com.offerdesk.module.user.career.domain.entity.DirectionParentRow;
import com.offerdesk.module.user.career.domain.entity.DirectionRuleRow;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.domain.entity.JobMarketSampleRow;
import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 公共岗位能力库的读写。公共表不包含 user_id 和原始 JD。 */
@Mapper
public interface CareerMarketMapper {

    @Select("SELECT id, title, company, city, salary_range, job_family, dedupe_hash, parse_engine "
            + "FROM jobs WHERE parse_status = 'PARSED' AND deleted_at IS NULL ORDER BY id ASC")
    List<JobEntity> listParsedJobs();

    @Select("SELECT id, title, company, city, salary_range, job_family, dedupe_hash, parse_engine "
            + "FROM jobs WHERE id = #{jobId} AND parse_status = 'PARSED' AND deleted_at IS NULL LIMIT 1")
    JobEntity findParsedJob(@Param("jobId") long jobId);

    @Select("SELECT id, user_id, job_id, content, req_type, weight, confidence, sort_no "
            + "FROM job_requirements WHERE job_id = #{jobId} ORDER BY sort_no ASC, id ASC")
    List<RequirementEntity> listRequirementsByJob(@Param("jobId") long jobId);

    @Select("SELECT capability_id, normalized_alias, c.name "
            + "FROM capability_aliases a JOIN capability_taxonomy c ON c.id = a.capability_id "
            + "WHERE a.enabled = 1 AND c.enabled = 1")
    List<CapabilityAliasEntity> listAliases();

    @Select("SELECT id AS capability_id, LOWER(TRIM(name)) AS normalized_alias, name "
            + "FROM capability_taxonomy WHERE enabled = 1")
    List<CapabilityAliasEntity> listCapabilities();

    @Select("SELECT id, code, name FROM capability_taxonomy WHERE enabled = 1 ORDER BY id ASC")
    List<CapabilityEntity> listCapabilityCatalog();

    /**
     * 职业方向 → 所属大类。只取有父级且启用的行：
     * 技术方向在库里 parent_code 为 NULL（它们是平铺的方向），这类行由调用方的内置表兜底。
     */
    @Select("SELECT code, parent_code FROM career_directions "
            + "WHERE parent_code IS NOT NULL AND enabled = 1")
    List<DirectionParentRow> listDirectionParents();

    /**
     * 岗位方向分类规则，按 priority 升序；调用方按 priority 分组还原成"一组关键词 → 一个方向"。
     * 表不存在或为空时由调用方回退到 resources/data/direction-rules.json。
     */
    @Select("SELECT direction_code, family_code, keyword, priority FROM direction_rules "
            + "WHERE enabled = 1 ORDER BY priority ASC, id ASC")
    List<DirectionRuleRow> listDirectionRules();

    @Select("SELECT id, code, name FROM capability_taxonomy WHERE code = #{code} AND enabled = 1 LIMIT 1")
    CapabilityEntity findCapability(@Param("code") String code);

    @Select("SELECT CONCAT(COUNT(*), ':', COALESCE(DATE_FORMAT(MAX(updated_at), '%Y%m%d%H%i%s'), '0')) "
            + "FROM capability_aliases WHERE enabled = 1")
    String aliasVersion();

    @Select("SELECT id, family_code, direction_code, cluster_key, canonical_title, sample_count, "
            + "confidence, status, last_seen_at FROM job_title_clusters WHERE cluster_key = #{clusterKey} LIMIT 1")
    CareerTitleClusterEntity findCluster(@Param("clusterKey") String clusterKey);

    @Select("SELECT id, family_code, direction_code, cluster_key, canonical_title, sample_count, "
            + "confidence, status, last_seen_at FROM job_title_clusters WHERE id = #{clusterId} LIMIT 1")
    CareerTitleClusterEntity findClusterById(@Param("clusterId") long clusterId);

    @Insert("INSERT INTO job_title_clusters (family_code, direction_code, cluster_key, canonical_title, "
            + "sample_count, confidence, status, last_seen_at) VALUES (#{familyCode}, #{directionCode}, "
            + "#{clusterKey}, #{canonicalTitle}, 0, 0, 'ACTIVE', NOW(3))")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertCluster(CareerTitleClusterEntity cluster);

    @Select("SELECT id FROM job_market_samples WHERE source_hash = #{sourceHash} LIMIT 1")
    Long findSampleId(@Param("sourceHash") String sourceHash);

    @Select("SELECT cluster_id FROM job_market_samples WHERE source_hash = #{sourceHash} LIMIT 1")
    Long findSampleClusterId(@Param("sourceHash") String sourceHash);

    @Insert("INSERT INTO job_market_samples (cluster_id, source_hash, normalized_title, company, city, "
            + "salary_range, family_code, direction_code, seniority, status, first_seen_at, last_seen_at) "
            + "VALUES (#{clusterId}, #{sourceHash}, #{normalizedTitle}, #{company,jdbcType=VARCHAR}, "
            + "#{city,jdbcType=VARCHAR}, #{salaryRange,jdbcType=VARCHAR}, #{familyCode}, "
            + "#{directionCode,jdbcType=VARCHAR}, #{seniority}, 'ACTIVE', NOW(3), NOW(3))")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertSample(JobMarketSampleRow sample);

    @Update("UPDATE job_market_samples SET cluster_id = #{clusterId}, normalized_title = #{normalizedTitle}, "
            + "company = #{company,jdbcType=VARCHAR}, city = #{city,jdbcType=VARCHAR}, "
            + "salary_range = #{salaryRange,jdbcType=VARCHAR}, family_code = #{familyCode}, "
            + "direction_code = #{directionCode,jdbcType=VARCHAR}, seniority = #{seniority}, "
            + "status = CASE WHEN status = 'EXCLUDED' THEN 'EXCLUDED' ELSE 'ACTIVE' END, "
            + "last_seen_at = NOW(3), updated_at = NOW(3) WHERE source_hash = #{sourceHash}")
    int updateSample(JobMarketSampleRow sample);

    @Delete("DELETE FROM job_market_sample_capabilities WHERE sample_id = #{sampleId}")
    int deleteSampleCapabilities(@Param("sampleId") long sampleId);

    @Delete("DELETE FROM job_market_samples WHERE source_hash = #{sourceHash}")
    int deleteSampleBySourceHash(@Param("sourceHash") String sourceHash);

    @Select("SELECT COUNT(*) FROM jobs WHERE dedupe_hash = #{dedupeHash} AND deleted_at IS NULL")
    long countActiveJobsByDedupeHash(@Param("dedupeHash") String dedupeHash);

    @Delete("DELETE m FROM job_market_samples m LEFT JOIN jobs j "
            + "ON j.dedupe_hash = m.source_hash AND j.deleted_at IS NULL "
            + "WHERE j.id IS NULL")
    int deleteOrphanSamples();

    @Insert("INSERT INTO job_market_sample_capabilities (sample_id, capability_id, importance) "
            + "VALUES (#{sampleId}, #{capabilityId}, #{importance})")
    int insertSampleCapability(@Param("sampleId") long sampleId,
            @Param("capabilityId") long capabilityId, @Param("importance") int importance);

    @Delete("DELETE FROM job_cluster_capabilities WHERE cluster_id = #{clusterId}")
    int deleteClusterCapabilities(@Param("clusterId") long clusterId);

    @Insert("INSERT INTO job_cluster_capabilities "
            + "(cluster_id, capability_id, sample_count, must_count, frequency, importance_avg, tier) "
            + "SELECT m.cluster_id, sc.capability_id, COUNT(DISTINCT sc.sample_id), "
            + "SUM(CASE WHEN sc.importance >= 3 THEN 1 ELSE 0 END), "
            + "ROUND(COUNT(DISTINCT sc.sample_id) / t.total, 4), ROUND(AVG(sc.importance), 2), "
            + "CASE WHEN COUNT(DISTINCT sc.sample_id) / t.total >= 0.6 "
            + "AND SUM(CASE WHEN sc.importance >= 3 THEN 1 ELSE 0 END) / COUNT(DISTINCT sc.sample_id) >= 0.5 "
            + "THEN 'CORE' WHEN COUNT(DISTINCT sc.sample_id) / t.total >= 0.3 THEN 'IMPORTANT' ELSE 'UNIQUE' END "
            + "FROM job_market_samples m "
            + "JOIN job_market_sample_capabilities sc ON sc.sample_id = m.id "
            + "JOIN (SELECT COUNT(*) AS total FROM job_market_samples "
            + "      WHERE cluster_id = #{clusterId} AND status = 'ACTIVE') t "
            + "WHERE m.cluster_id = #{clusterId} AND m.status = 'ACTIVE' "
            + "GROUP BY m.cluster_id, sc.capability_id, t.total")
    int recomputeClusterCapabilities(@Param("clusterId") long clusterId);

    @Select("SELECT COUNT(*) FROM job_market_samples WHERE cluster_id = #{clusterId} AND status = 'ACTIVE'")
    int countActiveSamples(@Param("clusterId") long clusterId);

    @Select("SELECT MAX(last_seen_at) FROM job_market_samples WHERE cluster_id = #{clusterId} AND status = 'ACTIVE'")
    LocalDateTime latestSeenAt(@Param("clusterId") long clusterId);

    @Update("UPDATE job_title_clusters SET sample_count = #{sampleCount}, confidence = #{confidence}, "
            + "last_seen_at = #{lastSeenAt,jdbcType=TIMESTAMP}, updated_at = NOW(3) WHERE id = #{clusterId}")
    int updateClusterSummary(@Param("clusterId") long clusterId,
            @Param("sampleCount") int sampleCount,
            @Param("confidence") BigDecimal confidence,
            @Param("lastSeenAt") LocalDateTime lastSeenAt);

    @Select("SELECT code, name, parent_code, description, sort_no FROM career_directions "
            + "WHERE enabled = 1 ORDER BY sort_no ASC, code ASC")
    List<CareerDirectionRow> listDirections();

    @Select("SELECT code, name, parent_code, description, sort_no FROM career_directions "
            + "WHERE code = #{code} AND enabled = 1 LIMIT 1")
    CareerDirectionRow findDirection(@Param("code") String code);

    @Select("SELECT id FROM job_title_clusters ORDER BY id ASC")
    List<Long> listClusterIds();

    @Select("SELECT COUNT(*) FROM job_title_clusters")
    int countClusters();

    @Select("SELECT COUNT(*) FROM job_market_samples WHERE status = 'ACTIVE'")
    int countAllActiveSamples();

    @Select("SELECT COUNT(*) FROM job_market_samples WHERE direction_code = #{directionCode} "
            + "AND status = 'ACTIVE'")
    int countDirectionSamples(@Param("directionCode") String directionCode);

    @Select("SELECT COUNT(*) FROM job_market_samples WHERE family_code = #{familyCode} "
            + "AND status = 'ACTIVE'")
    int countFamilySamples(@Param("familyCode") String familyCode);

    @Select("SELECT c.code, c.name, cc.sample_count, cc.must_count, cc.frequency, "
            + "cc.importance_avg, cc.tier "
            + "FROM job_cluster_capabilities cc "
            + "JOIN capability_taxonomy c ON c.id = cc.capability_id "
            + "WHERE cc.cluster_id = #{clusterId} AND c.enabled = 1 "
            + "ORDER BY cc.frequency DESC, c.id ASC")
    List<CareerCapabilityStatRow> listClusterCapabilities(@Param("clusterId") long clusterId);

    @Select("SELECT c.code, c.name, COUNT(DISTINCT sc.sample_id) AS sample_count, "
            + "SUM(CASE WHEN sc.importance >= 3 THEN 1 ELSE 0 END) AS must_count, "
            + "ROUND(COUNT(DISTINCT sc.sample_id) / t.total, 4) AS frequency, "
            + "ROUND(AVG(sc.importance), 2) AS importance_avg, "
            + "CASE WHEN COUNT(DISTINCT sc.sample_id) / t.total >= 0.6 "
            + "AND SUM(CASE WHEN sc.importance >= 3 THEN 1 ELSE 0 END) "
            + "/ COUNT(DISTINCT sc.sample_id) >= 0.5 THEN 'CORE' "
            + "WHEN COUNT(DISTINCT sc.sample_id) / t.total >= 0.3 THEN 'IMPORTANT' "
            + "ELSE 'UNIQUE' END AS tier "
            + "FROM job_market_samples m "
            + "JOIN job_market_sample_capabilities sc ON sc.sample_id = m.id "
            + "JOIN capability_taxonomy c ON c.id = sc.capability_id "
            + "JOIN (SELECT COUNT(*) AS total FROM job_market_samples "
            + "      WHERE direction_code = #{directionCode} AND status = 'ACTIVE') t "
            + "WHERE m.direction_code = #{directionCode} AND m.status = 'ACTIVE' AND c.enabled = 1 "
            + "GROUP BY c.id, c.code, c.name, t.total "
            + "ORDER BY frequency DESC, c.id ASC")
    List<CareerCapabilityStatRow> listDirectionCapabilities(@Param("directionCode") String directionCode);

    @Select("SELECT c.code, c.name, COUNT(DISTINCT sc.sample_id) AS sample_count, "
            + "SUM(CASE WHEN sc.importance >= 3 THEN 1 ELSE 0 END) AS must_count, "
            + "ROUND(COUNT(DISTINCT sc.sample_id) / t.total, 4) AS frequency, "
            + "ROUND(AVG(sc.importance), 2) AS importance_avg, "
            + "CASE WHEN COUNT(DISTINCT sc.sample_id) / t.total >= 0.6 "
            + "AND SUM(CASE WHEN sc.importance >= 3 THEN 1 ELSE 0 END) "
            + "/ COUNT(DISTINCT sc.sample_id) >= 0.5 THEN 'CORE' "
            + "WHEN COUNT(DISTINCT sc.sample_id) / t.total >= 0.3 THEN 'IMPORTANT' "
            + "ELSE 'UNIQUE' END AS tier "
            + "FROM job_market_samples m "
            + "JOIN job_market_sample_capabilities sc ON sc.sample_id = m.id "
            + "JOIN capability_taxonomy c ON c.id = sc.capability_id "
            + "JOIN (SELECT COUNT(*) AS total FROM job_market_samples "
            + "      WHERE family_code = #{familyCode} AND status = 'ACTIVE') t "
            + "WHERE m.family_code = #{familyCode} AND m.status = 'ACTIVE' AND c.enabled = 1 "
            + "GROUP BY c.id, c.code, c.name, t.total "
            + "ORDER BY frequency DESC, c.id ASC")
    List<CareerCapabilityStatRow> listFamilyCapabilities(@Param("familyCode") String familyCode);

    @Select("SELECT c.code, c.name, dc.tier "
            + "FROM direction_capabilities dc "
            + "JOIN capability_taxonomy c ON c.id = dc.capability_id "
            + "WHERE dc.direction_code = #{code} AND dc.source = 'BASELINE' "
            + "AND dc.enabled = 1 AND c.enabled = 1 "
            + "ORDER BY dc.sort_no ASC, c.id ASC")
    List<CareerCapabilityStatRow> listBaselineCapabilities(@Param("code") String code);

    @Delete("DELETE FROM job_title_clusters WHERE id = #{clusterId} "
            + "AND NOT EXISTS (SELECT 1 FROM job_market_samples m WHERE m.cluster_id = #{clusterId})")
    int deleteEmptyCluster(@Param("clusterId") long clusterId);
}
