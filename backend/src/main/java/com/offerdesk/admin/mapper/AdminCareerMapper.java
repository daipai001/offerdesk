package com.offerdesk.admin.mapper;

import com.offerdesk.admin.entity.CareerClusterRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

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
            + "AND c.sample_count &gt;= #{minSamples} </if>";

    @Select("<script>" + COLUMNS + FILTERS
            + "ORDER BY c.sample_count DESC, c.updated_at DESC, c.id ASC LIMIT #{limit}</script>")
    List<CareerClusterRow> list(@Param("q") String q,
            @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode,
            @Param("minSamples") Integer minSamples,
            @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM job_title_clusters c " + FILTERS + "</script>")
    long count(@Param("q") String q,
            @Param("familyCode") String familyCode,
            @Param("directionCode") String directionCode,
            @Param("minSamples") Integer minSamples);

    @Select(COLUMNS + "WHERE c.id = #{id} LIMIT 1")
    CareerClusterRow findById(@Param("id") long id);
}
