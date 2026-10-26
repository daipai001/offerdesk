package com.offerdesk.entity;

import java.time.LocalDateTime;

/**
 * resume_versions 表映射。item_snapshot 是创建版本时的条目 JSON 快照，
 * 已经生成的版本不会被后续编辑改动。
 */
public class ResumeVersionEntity {

    public Long id;
    public Long userId;
    public String name;
    public String itemSnapshot;
    public Boolean isDefault;
    public LocalDateTime createdAt;
}
