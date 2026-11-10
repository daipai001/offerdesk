package com.offerdesk.module.admin.career.mapper;

import com.offerdesk.module.admin.career.domain.entity.CareerClusterRow;
import com.offerdesk.module.admin.career.domain.entity.CareerSampleRow;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 管理端岗位能力库查询。只读公共聚合表，不触碰用户私人数据。 */
@Mapper
public interface AdminCareerMapper {

    String COLUMNS = "SELECT c.id, c.family_code, f.name AS family_name, c.direction_code, "
            + "d.name AS direction_name, c.canonical_title, c.sample_count, c.confidence, "
            + "c.status, c.last_seen_at, "
            + "(SELECT COUNT(*) FROM job_cluster_capabilities cc "
            + " WHERE cc.cluster_id = c.id AND cc.tier = 'CORE') AS core_count, "
            + "(SELECT COUNT(*) FROM job_cluster_capabilities cc "
            + " WHERE cc.cluster_id = c.id AND cc.tier = 'IMPORTANT') AS important_count "
            + "FROM job_title_clusters c "
            + "JOIN career_directions f ON f.code = c.family_code "
            + "LEFT JOIN career_directions d ON d.code = c.direction_code ";

    String FILTERS = "WHERE 1 = 1 "
            + "<if test='q != null and q != \"\"'>"
            + "AND (c.canonical_title LIKE CONCAT('%', #{q}, '%') "
            + "OR c.cluster_key LIKE CONCAT('%', #{q}, '%')) </if>"
            + "<if test='familyCode != null and familyCode != \"\"'>"
            + "AND c.family_code = #{familyCode} </if>"
            + "<if test='directionCode != null and directionCode != \"\"'>"
            + "AND c.direction_code = #{directionCode} </if>"
            + "<if test='minSamples != null and minSamples > 0'>"
            + "AND c.sample_count &gt;= #{minSamples} </if>"
            + "<if test='unclassified != null and unclassified'>"
            + "AND c.direction_code IS NULL </if>";

    @Select("<script>" + COLUMNS + FILTERS
            + "ORDER BY c.sample_count DESC, c.updated_at DESC, c.id ASC "
            + "LIMIT #{limit} OFFSET #{offset}</script>")
    List<CareerClusterRow> list(@Param("q") String q,
            @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode,
            @Param("minSamples") Integer minSamples,
            @Param("unclassified") Boolean unclassified,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) FROM job_title_clusters c " + FILTERS + "</script>")
    long count(@Param("q") String q,
            @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode,
            @Param("minSamples") Integer minSamples,
            @Param("unclassified") Boolean unclassified);

    @Select("SELECT id, user_id FROM jobs WHERE parse_status = 'PARSED' AND deleted_at IS NULL "
            + "ORDER BY id ASC")
    List<JobEntity> listParsedJobOwners();

    @Select("SELECT id, user_id FROM jobs WHERE id = #{id} AND parse_status = 'PARSED' "
            + "AND deleted_at IS NULL LIMIT 1")
    JobEntity findParsedJobOwner(@Param("id") long id);

    @Select(COLUMNS + "WHERE c.id = #{id} LIMIT 1")
    CareerClusterRow findById(@Param("id") long id);

    @Update("UPDATE job_title_clusters SET family_code = #{familyCode}, "
            + "direction_code = #{directionCode,jdbcType=VARCHAR}, updated_at = NOW(3) "
            + "WHERE id = #{id}")
    int updateClusterClassification(@Param("id") long id,
            @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode);

    @Update("UPDATE job_market_samples SET family_code = #{familyCode}, "
            + "direction_code = #{directionCode,jdbcType=VARCHAR}, updated_at = NOW(3) "
            + "WHERE cluster_id = #{clusterId}")
    int updateSamplesClassification(@Param("clusterId") long clusterId,
            @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode);

    @Select("SELECT id, cluster_id, normalized_title, company, city, salary_range, seniority, "
            + "status, first_seen_at, last_seen_at FROM job_market_samples "
            + "WHERE cluster_id = #{clusterId} ORDER BY last_seen_at DESC, id DESC")
    List<CareerSampleRow> listSamples(@Param("clusterId") long clusterId);

    @Select("SELECT id, cluster_id, normalized_title, company, city, salary_range, seniority, "
            + "status, first_seen_at, last_seen_at FROM job_market_samples "
            + "WHERE id = #{id} LIMIT 1")
    CareerSampleRow findSampleById(@Param("id") long id);

    @Update("UPDATE job_market_samples SET status = #{status}, updated_at = NOW(3) WHERE id = #{id}")
    int updateSampleStatus(@Param("id") long id, @Param("status") String status);

    @Insert("INSERT INTO capability_aliases (capability_id, alias, normalized_alias) "
            + "VALUES (#{capabilityId}, #{alias}, #{normalizedAlias}) "
            + "ON DUPLICATE KEY UPDATE capability_id = VALUES(capability_id), alias = VALUES(alias), "
            + "updated_at = CURRENT_TIMESTAMP(3)")
    int upsertCapabilityAlias(@Param("capabilityId") long capabilityId,
            @Param("alias") String alias, @Param("normalizedAlias") String normalizedAlias);

    @Update("UPDATE job_market_samples SET cluster_id = #{targetId}, family_code = #{familyCode}, "
            + "direction_code = #{directionCode,jdbcType=VARCHAR}, updated_at = NOW(3) "
            + "WHERE cluster_id = #{sourceId}")
    int moveSamples(@Param("sourceId") long sourceId, @Param("targetId") long targetId,
            @Param("familyCode") String familyCode, @Param("directionCode") String directionCode);

    @Delete("DELETE FROM job_title_clusters WHERE id = #{id}")
    int deleteCluster(@Param("id") long id);

    @Update("<script>UPDATE job_market_samples SET cluster_id = #{targetId}, "
            + "family_code = #{familyCode}, direction_code = #{directionCode,jdbcType=VARCHAR}, "
            + "updated_at = NOW(3) WHERE cluster_id = #{sourceId} AND id IN "
            + "<foreach item='id' collection='sampleIds' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    int moveSelectedSamples(@Param("sourceId") long sourceId, @Param("targetId") long targetId,
            @Param("sampleIds") List<Long> sampleIds, @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode);
}
