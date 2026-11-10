package com.offerdesk.module.user.job.mapper;

import com.offerdesk.module.user.job.domain.entity.JobFamilyRuleEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 岗位族规则读取：运行时把运营发布的关键词补进岗位族映射。
 *
 * <p>只取当前生效版本（enabled = 1 且 version_no 最大）：发布/回滚时旧版本行已停用，
 * 这里再做一次版本过滤是为了防止历史脏数据混入。
 */
@Mapper
public interface JobFamilyRuleMapper {

    @Select("SELECT family, keywords FROM job_family_rules WHERE enabled = 1 "
            + "AND version_no = (SELECT MAX(version_no) FROM job_family_rules WHERE enabled = 1)")
    List<JobFamilyRuleEntity> listActive();
}
