package com.offerdesk.module.user.resume.domain.entity;

import java.time.LocalDateTime;

/**
 * resume_versions 表映射。item_snapshot 是该版本当前的条目 JSON；
 * 版本是同一份简历下的可编辑副本，切换版本时会把快照加载回能力库。
 */
public class ResumeVersionEntity {

    public Long id;
    public Long userId;
    /** 版本所属简历；版本名和默认版本都在同一份简历内唯一。 */
    public Long resumeId;
    public String name;
    public String itemSnapshot;
    public Boolean isDefault;
    public LocalDateTime createdAt;
    /** 归档后不再出现在版本列表，历史报告仍可按 id 读取。 */
    public LocalDateTime archivedAt;
}
