package com.offerdesk.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.dto.ResumeItemCreateRequest;
import com.offerdesk.dto.ResumeItemUpdateRequest;
import com.offerdesk.dto.ResumeImportItem;
import com.offerdesk.entity.ResumeItemEntity;
import com.offerdesk.entity.ResumeVersionEntity;
import com.offerdesk.mapper.ResumeMapper;
import com.offerdesk.vo.ResumeBatchDeleteResponse;
import com.offerdesk.vo.ResumeDeleteResponse;
import com.offerdesk.vo.ResumeItemMutationResponse;
import com.offerdesk.vo.ResumeItemVO;
import com.offerdesk.vo.ResumeResponse;
import com.offerdesk.vo.ResumeVersionVO;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 能力库服务：条目增删改查 + 每次变更自动生成简历版本快照。
 * 快照使用当前条目列表生成，已生成的版本不会被后续编辑改写。
 */
@Service
public class ResumeService {

    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> CATEGORIES = Set.of("PROJECT", "INTERNSHIP", "SKILL", "AWARD");
    private static final int MAX_TAGS = 10;
    private static final int MAX_TAG_LENGTH = 64;

    private final ResumeMapper resumeMapper;
    private final ObjectMapper objectMapper;

    public ResumeService(ResumeMapper resumeMapper, ObjectMapper objectMapper) {
        this.resumeMapper = resumeMapper;
        this.objectMapper = objectMapper;
    }

    /** 能力库首页：当前默认版本、全部有效条目和版本列表。 */
    public ResumeResponse overview() {
        long userId = RequestContext.requireUserId();
        List<ResumeItemEntity> items = resumeMapper.listItems(userId);
        ResumeVersionEntity defaultVersion = resumeMapper.findDefaultVersion(userId);
        List<ResumeVersionEntity> versions = resumeMapper.listVersions(userId);
        return new ResumeResponse(
                toVersionVO(defaultVersion),
                items.stream().map(this::toItemVO).toList(),
                versions.stream().map(this::toVersionVO).toList(),
                defaultVersion == null ? null : Long.toString(defaultVersion.id));
    }

    /**
     * 新增能力条目：保存原始标签与归一标签，然后生成一个新的默认版本快照。
     */
    @Transactional
    public ResumeItemMutationResponse create(ResumeItemCreateRequest request) {
        long userId = RequestContext.requireUserId();
        String category = normalizeCategory(request.category());
        List<String> rawTags = cleanTags(request.skillTags());
        List<String> normalizedTags = normalizeTags(rawTags);

        ResumeItemEntity item = new ResumeItemEntity();
        item.userId = userId;
        item.category = category;
        item.title = request.title().trim();
        item.content = request.content().trim();
        item.metrics = blankToNull(request.metrics());
        item.skillTags = writeJson(normalizedTags);
        item.rawTags = writeJson(rawTags);
        resumeMapper.insertItem(item);

        ResumeItemEntity saved = resumeMapper.findItem(userId, item.id);
        ResumeVersionEntity snapshot = createSnapshot(userId);
        return toMutation(saved, Long.toString(snapshot.id));
    }

    /**
     * 修改能力条目：version 做乐观锁，skill_tags 提交时全量替换，随后生成新快照。
     */
    @Transactional
    public ResumeItemMutationResponse update(long id, ResumeItemUpdateRequest request) {
        long userId = RequestContext.requireUserId();
        ResumeItemEntity item = requireItem(userId, id);
        if (request.version() == null || !request.version().equals(item.version)) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        if (request.category() != null) {
            String category = request.category().trim().toUpperCase(Locale.ROOT);
            if (!Set.of("PROJECT", "INTERNSHIP", "SKILL", "AWARD").contains(category)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "category 非法");
            }
            item.category = category;
        }
        if (request.title() != null) {
            String title = request.title().trim();
            if (title.isEmpty()) {
                throw new BizException(ErrorCode.INVALID_PARAM, "title 不能为空");
            }
            item.title = title;
        }
        if (request.content() != null) {
            String content = request.content().trim();
            if (content.isEmpty()) {
                throw new BizException(ErrorCode.INVALID_PARAM, "content 不能为空");
            }
            item.content = content;
        }
        if (request.metrics() != null) {
            item.metrics = blankToNull(request.metrics());
        }
        if (request.skillTags() != null) {
            List<String> rawTags = cleanTags(request.skillTags());
            item.rawTags = writeJson(rawTags);
            item.skillTags = writeJson(normalizeTags(rawTags));
        }

        item.version = request.version();
        if (resumeMapper.updateItem(item) == 0) {
            throw new BizException(ErrorCode.VERSION_CONFLICT);
        }

        ResumeItemEntity saved = resumeMapper.findItem(userId, id);
        ResumeVersionEntity snapshot = createSnapshot(userId);
        return toMutation(saved, Long.toString(snapshot.id));
    }

    /**
     * 删除能力条目：软删，历史版本快照和报告引用保持不变。
     */
    @Transactional
    public ResumeDeleteResponse delete(long id) {
        long userId = RequestContext.requireUserId();
        requireItem(userId, id);
        if (resumeMapper.softDeleteItem(userId, id) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        createSnapshot(userId);
        return new ResumeDeleteResponse(true);
    }

    /**
     * 批量删除：逐条软删，只生成一次新版本快照。
     * 不属于当前用户或已删除的 id 会被跳过。
     */
    @Transactional
    public ResumeBatchDeleteResponse deleteBatch(List<String> ids) {
        long userId = RequestContext.requireUserId();
        Set<Long> uniqueIds = new LinkedHashSet<>();
        for (String raw : ids) {
            try {
                uniqueIds.add(Long.parseLong(raw.trim()));
            } catch (RuntimeException ignored) {
                // 非数字 id 直接跳过，不让整批失败。
            }
        }
        int deleted = 0;
        for (Long id : uniqueIds) {
            if (resumeMapper.findItem(userId, id) == null) {
                continue;
            }
            deleted += resumeMapper.softDeleteItem(userId, id);
        }
        if (deleted == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "没有可删除的能力条目");
        }
        createSnapshot(userId);
        return new ResumeBatchDeleteResponse(deleted);
    }

    /**
     * 简历导入确认：批量写入能力条目，并生成一个新的默认版本快照。
     */
    @Transactional
    public ResumeVersionEntity importItems(long userId, List<ResumeImportItem> drafts) {
        if (drafts == null || drafts.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "没有可导入的能力条目");
        }
        for (ResumeImportItem draft : drafts) {
            String category = normalizeCategory(draft.category());
            String title = draft.title() == null ? "" : draft.title().trim();
            String content = draft.content() == null ? "" : draft.content().trim();
            if (content.isEmpty()) {
                continue;
            }
            if (title.isEmpty()) {
                title = content.length() > 40 ? content.substring(0, 40) : content;
            }
            List<String> rawTags = cleanTags(draft.skillTags());
            ResumeItemEntity item = new ResumeItemEntity();
            item.userId = userId;
            item.category = category;
            item.title = title.length() > 200 ? title.substring(0, 200) : title;
            item.content = content;
            item.metrics = blankToNull(draft.metrics());
            item.skillTags = writeJson(normalizeTags(rawTags));
            item.rawTags = writeJson(rawTags);
            resumeMapper.insertItem(item);
        }
        return createSnapshot(userId);
    }

    private ResumeItemEntity requireItem(long userId, long id) {
        ResumeItemEntity item = resumeMapper.findItem(userId, id);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return item;
    }

    private String normalizeCategory(String category) {
        String value = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(value)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "category 非法");
        }
        return value;
    }

    /** 原始标签：去空白、去重、限制 10 个和 64 字符。 */
    private List<String> cleanTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return List.of();
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String tag : tags) {
            if (tag == null) {
                continue;
            }
            String value = tag.trim();
            if (value.isEmpty()) {
                continue;
            }
            if (value.length() > MAX_TAG_LENGTH) {
                value = value.substring(0, MAX_TAG_LENGTH);
            }
            unique.putIfAbsent(value.toLowerCase(Locale.ROOT), value);
            if (unique.size() >= MAX_TAGS) {
                break;
            }
        }
        return new ArrayList<>(unique.values());
    }

    /** 归一标签：优先使用 skill_alias_rules 的标准名，没有规则时保留原值。 */
    private List<String> normalizeTags(List<String> rawTags) {
        Set<String> normalized = new LinkedHashSet<>();
        for (String tag : rawTags) {
            String canonical = resumeMapper.findCanonicalSkill(tag.toLowerCase(Locale.ROOT));
            normalized.add(canonical == null || canonical.isBlank() ? tag : canonical.trim());
        }
        return normalized.stream().limit(MAX_TAGS).toList();
    }

    /**
     * 基于当前条目生成新版本，并把新版本设为默认。历史版本保留原快照。
     */
    private ResumeVersionEntity createSnapshot(long userId) {
        List<ResumeItemEntity> items = resumeMapper.listItems(userId);
        String json = writeJson(snapshotRows(items));

        resumeMapper.clearDefault(userId);
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.userId = userId;
        version.name = "v" + (resumeMapper.countVersions(userId) + 1);
        version.itemSnapshot = json;
        version.isDefault = true;
        resumeMapper.insertVersion(version);
        return version;
    }

    private List<Map<String, Object>> snapshotRows(List<ResumeItemEntity> items) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ResumeItemEntity item : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", Long.toString(item.id));
            row.put("category", item.category);
            row.put("title", item.title);
            row.put("content", item.content);
            row.put("metrics", item.metrics);
            row.put("skill_tags", readTags(item.skillTags));
            row.put("raw_tags", readTags(item.rawTags));
            row.put("version", item.version);
            row.put("updated_at", item.updatedAt == null ? null
                    : item.updatedAt.atOffset(ZoneOffset.UTC).toString());
            rows.add(row);
        }
        return rows;
    }

    private ResumeItemVO toItemVO(ResumeItemEntity item) {
        return new ResumeItemVO(
                Long.toString(item.id),
                item.category,
                item.title,
                item.content,
                item.metrics,
                readTags(item.skillTags),
                readTags(item.rawTags),
                item.version == null ? 1 : item.version,
                toOffset(item.updatedAt));
    }

    private ResumeItemMutationResponse toMutation(ResumeItemEntity item, String snapshotId) {
        List<String> normalizedTags = readTags(item.skillTags);
        return new ResumeItemMutationResponse(
                Long.toString(item.id),
                item.category,
                item.title,
                item.content,
                item.metrics,
                normalizedTags,
                readTags(item.rawTags),
                normalizedTags,
                item.version == null ? 1 : item.version,
                snapshotId,
                toOffset(item.updatedAt));
    }

    private ResumeVersionVO toVersionVO(ResumeVersionEntity version) {
        if (version == null) {
            return null;
        }
        return new ResumeVersionVO(
                Long.toString(version.id),
                version.name,
                Boolean.TRUE.equals(version.isDefault),
                snapshotItemCount(version.itemSnapshot),
                toOffset(version.createdAt));
    }

    private int snapshotItemCount(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return 0;
        }
        try {
            JsonNode node = objectMapper.readTree(snapshot);
            return node.isArray() ? node.size() : 0;
        } catch (JsonProcessingException ex) {
            return 0;
        }
    }

    private List<String> readTags(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "能力库数据序列化失败");
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null
                : value.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).toOffsetDateTime();
    }
}
