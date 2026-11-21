package com.offerdesk.module.user.resume.service.impl;

import com.offerdesk.module.user.resume.service.ResumeService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemCreateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemUpdateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeItemEntity;
import com.offerdesk.module.user.resume.domain.entity.ResumeVersionEntity;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.resume.domain.vo.ResumeBatchDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeDeleteResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemMutationResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeSummaryVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionDetailVO;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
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

import com.offerdesk.common.util.UserTime;
import com.offerdesk.common.util.Strings;
/**
 * 能力库服务：简历管理（最多 3 份，可切换）+ 条目增删改查 + 每次变更自动生成版本快照。
 * 能力条目和版本都挂在某一份简历下，能力库的所有写操作都作用于「当前简历」，
 * 快照使用当前条目列表生成，已生成的版本不会被后续编辑改写。
 */
@Service
public class ResumeServiceImpl implements ResumeService {

    private static final Set<String> CATEGORIES = Set.of("PROJECT", "INTERNSHIP", "SKILL", "AWARD");
    private static final int MAX_TAGS = 10;
    private static final int MAX_TAG_LENGTH = 64;
    /** 一个用户最多能保存的简历份数。 */
    private static final int MAX_RESUMES = 3;
    private static final int MAX_RESUME_NAME_LENGTH = 40;
    private static final String DEFAULT_RESUME_NAME = "我的简历";

    private final ResumeMapper resumeMapper;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;

    public ResumeServiceImpl(ResumeMapper resumeMapper, UserMapper userMapper, ObjectMapper objectMapper) {
        this.resumeMapper = resumeMapper;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
    }

    /** 能力库首页：当前简历、该简历的全部有效条目、版本列表，以及可切换的简历列表。 */
    @Transactional
    public ResumeResponse overview() {
        long userId = RequestContext.requireUserId();
        ResumeEntity current = ensureCurrentResume(userId);
        List<ResumeItemEntity> items = resumeMapper.listItems(userId, current.id);
        ResumeVersionEntity defaultVersion = resumeMapper.findDefaultVersion(userId, current.id);
        List<ResumeVersionEntity> versions = resumeMapper.listVersions(userId, current.id);
        return new ResumeResponse(
                toVersionVO(defaultVersion),
                items.stream().map(this::toItemVO).toList(),
                versions.stream().map(this::toVersionVO).toList(),
                defaultVersion == null ? null : Long.toString(defaultVersion.id),
                toResumeVO(current, items.size()),
                listResumeVOs(userId),
                MAX_RESUMES);
    }

    /**
     * 新建简历：数量上限 3 份，名称用户内唯一；新建后直接成为当前简历。
     */
    @Transactional
    public ResumeSummaryVO createResume(String rawName) {
        long userId = RequestContext.requireUserId();
        lockUser(userId);
        if (resumeMapper.countResumes(userId) >= MAX_RESUMES) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "最多只能保存 " + MAX_RESUMES + " 份简历，请先删除一份");
        }
        String name = normalizeResumeName(rawName);
        if (resumeMapper.countResumesByName(userId, name) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "简历名已存在，换一个名字");
        }
        // 新简历成为当前简历前，先清掉旧的当前标记（uk_user_current 只允许一个）。
        resumeMapper.clearCurrentResume(userId);
        ResumeEntity resume = new ResumeEntity();
        resume.userId = userId;
        resume.name = name;
        resume.isCurrent = true;
        resumeMapper.insertResume(resume);
        return toResumeVO(resumeMapper.findResume(userId, resume.id), 0);
    }

    /** 重命名简历：只改名字，不动条目和版本。 */
    @Transactional
    public ResumeSummaryVO renameResume(long id, String rawName) {
        long userId = RequestContext.requireUserId();
        lockUser(userId);
        ResumeEntity resume = requireResume(userId, id);
        String name = normalizeResumeName(rawName);
        if (!name.equals(resume.name)) {
            if (resumeMapper.countResumesByName(userId, name) > 0) {
                throw new BizException(ErrorCode.DUPLICATE_RESOURCE, "简历名已存在，换一个名字");
            }
            resumeMapper.renameResume(userId, id, name);
        }
        ResumeEntity saved = resumeMapper.findResume(userId, id);
        return toResumeVO(saved, resumeMapper.listItems(userId, id).size());
    }

    /**
     * 切换当前简历：后续的能力库编辑和匹配都以这份简历为准。
     */
    @Transactional
    public ResumeSummaryVO switchResume(long id) {
        long userId = RequestContext.requireUserId();
        lockUser(userId);
        requireResume(userId, id);
        resumeMapper.clearCurrentResume(userId);
        if (resumeMapper.markCurrentResume(userId, id) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        ResumeEntity saved = resumeMapper.findResume(userId, id);
        return toResumeVO(saved, resumeMapper.listItems(userId, id).size());
    }

    /**
     * 删除简历：软删简历及其条目；至少要保留一份，删掉当前简历时自动切到剩下最早的一份。
     */
    @Transactional
    public ResumeDeleteResponse deleteResume(long id) {
        long userId = RequestContext.requireUserId();
        lockUser(userId);
        ResumeEntity resume = requireResume(userId, id);
        if (resumeMapper.countResumes(userId) <= 1) {
            throw new BizException(ErrorCode.INVALID_PARAM, "至少要保留一份简历");
        }
        boolean wasCurrent = Boolean.TRUE.equals(resume.isCurrent);
        resumeMapper.softDeleteResume(userId, id);
        resumeMapper.softDeleteItemsByResume(userId, id);
        if (wasCurrent) {
            List<ResumeEntity> remaining = resumeMapper.listResumes(userId);
            if (!remaining.isEmpty()) {
                resumeMapper.markCurrentResume(userId, remaining.get(0).id);
            }
        }
        return new ResumeDeleteResponse(true);
    }

    /**
     * 新增能力条目：写入当前简历，然后生成一个新的默认版本快照。
     */
    @Transactional
    public ResumeItemMutationResponse create(ResumeItemCreateRequest request) {
        long userId = RequestContext.requireUserId();
        ResumeEntity resume = ensureCurrentResume(userId);
        String category = normalizeCategory(request.category());
        List<String> rawTags = cleanTags(request.skillTags());
        List<String> normalizedTags = normalizeTags(rawTags);

        ResumeItemEntity item = new ResumeItemEntity();
        item.userId = userId;
        item.resumeId = resume.id;
        item.category = category;
        item.title = request.title().trim();
        item.content = request.content().trim();
        item.metrics = Strings.blankToNull(request.metrics());
        item.skillTags = writeJson(normalizedTags);
        item.rawTags = writeJson(rawTags);
        resumeMapper.insertItem(item);

        ResumeItemEntity saved = resumeMapper.findItem(userId, item.id);
        ResumeVersionEntity active = syncActiveVersion(userId, resume.id);
        return toMutation(saved, Long.toString(active.id));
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
            if (!CATEGORIES.contains(category)) {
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
            item.metrics = Strings.blankToNull(request.metrics());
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
        // 快照同步在条目所属的那份简历上，而不是当前简历。
        ResumeVersionEntity active = syncActiveVersion(userId, saved.resumeId);
        return toMutation(saved, Long.toString(active.id));
    }

    /**
     * 删除能力条目：软删，历史版本快照和报告引用保持不变。
     */
    @Transactional
    public ResumeDeleteResponse delete(long id) {
        long userId = RequestContext.requireUserId();
        ResumeItemEntity item = requireItem(userId, id);
        if (resumeMapper.softDeleteItem(userId, id) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        syncActiveVersion(userId, item.resumeId);
        return new ResumeDeleteResponse(true);
    }

    /**
     * 批量删除：逐条软删，按所属简历分别生成一次新版本快照。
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
        Map<Long, Integer> deletedByResume = new LinkedHashMap<>();
        for (Long id : uniqueIds) {
            ResumeItemEntity item = resumeMapper.findItem(userId, id);
            if (item == null) {
                continue;
            }
            if (resumeMapper.softDeleteItem(userId, id) > 0) {
                deletedByResume.merge(item.resumeId, 1, Integer::sum);
            }
        }
        if (deletedByResume.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "没有可删除的能力条目");
        }
        for (Long resumeId : deletedByResume.keySet().stream().sorted().toList()) {
            syncActiveVersion(userId, resumeId);
        }
        int deleted = deletedByResume.values().stream().mapToInt(Integer::intValue).sum();
        return new ResumeBatchDeleteResponse(deleted);
    }

    /**
     * 简历导入确认：批量写入指定简历的能力条目，并同步当前版本快照。
     */
    @Transactional
    public ResumeVersionEntity importItems(long userId, long resumeId, List<ResumeImportItem> drafts) {
        if (drafts == null || drafts.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "没有可导入的能力条目");
        }
        ResumeEntity resume = requireResume(userId, resumeId);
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
            item.resumeId = resume.id;
            item.category = category;
            item.title = title.length() > 200 ? title.substring(0, 200) : title;
            item.content = content;
            item.metrics = Strings.blankToNull(draft.metrics());
            item.skillTags = writeJson(normalizeTags(rawTags));
            item.rawTags = writeJson(rawTags);
            resumeMapper.insertItem(item);
        }
        return syncActiveVersion(userId, resume.id);
    }

    /**
     * 当前简历：没有就懒创建一份，保证老用户和全新用户都能直接用能力库。
     * 只会在用户确实一份简历都没有时创建，避免与 uk_user_current 唯一约束冲突。
     */
    private ResumeEntity ensureCurrentResume(long userId) {
        ResumeEntity current = resumeMapper.findCurrentResume(userId);
        if (current != null) {
            return current;
        }
        // 只有确实需要修复/创建当前简历时才锁用户，普通读取不加锁。
        lockUser(userId);
        current = resumeMapper.findCurrentResume(userId);
        if (current != null) {
            return current;
        }
        List<ResumeEntity> exists = resumeMapper.listResumes(userId);
        if (!exists.isEmpty()) {
            for (ResumeEntity candidate : exists) {
                if (resumeMapper.markCurrentResume(userId, candidate.id) > 0) {
                    ResumeEntity marked = resumeMapper.findResume(userId, candidate.id);
                    if (marked != null) {
                        return marked;
                    }
                }
            }
        }
        ResumeEntity resume = new ResumeEntity();
        resume.userId = userId;
        resume.name = DEFAULT_RESUME_NAME;
        resume.isCurrent = true;
        resumeMapper.insertResume(resume);
        return resumeMapper.findResume(userId, resume.id);
    }

    /** 供简历导入等模块复用：确保用户有一份当前简历。 */
    @Transactional
    public ResumeEntity currentResume(long userId) {
        return ensureCurrentResume(userId);
    }

    /** 历史报告/投递展示用：允许读取已软删简历的名称。 */
    public ResumeEntity findResumeIncludingDeleted(long userId, long id) {
        return resumeMapper.findResumeIncludingDeleted(userId, id);
    }

    /**
     * 查看某个版本当时保存的完整内容。版本快照只读，不会影响当前能力库。
     */
    @Transactional(readOnly = true)
    public ResumeVersionDetailVO versionDetail(long versionId) {
        long userId = RequestContext.requireUserId();
        ResumeVersionEntity version = resumeMapper.findVersion(userId, versionId);
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在");
        }
        return new ResumeVersionDetailVO(
                Long.toString(version.id),
                version.name,
                Boolean.TRUE.equals(version.isDefault),
                snapshotItemCount(version.itemSnapshot),
                UserTime.toOffset(version.createdAt),
                parseSnapshotItems(version.itemSnapshot));
    }

    /** 把版本快照里的条目复制进当前能力库，供切换版本使用。 */
    private void insertSnapshotItems(long userId, long resumeId, List<ResumeItemVO> snapshot) {
        for (ResumeItemVO source : snapshot) {
            String content = source.content() == null ? "" : source.content().trim();
            if (content.isEmpty()) {
                continue;
            }
            String title = source.title() == null ? "" : source.title().trim();
            if (title.isEmpty()) {
                title = content.length() > 40 ? content.substring(0, 40) : content;
            }
            String category = source.category() == null ? ""
                    : source.category().trim().toUpperCase(Locale.ROOT);
            if (!CATEGORIES.contains(category)) {
                category = "PROJECT";
            }
            List<String> skillTags = source.skillTags() == null ? List.of() : source.skillTags();
            List<String> rawTags = source.rawTags() == null || source.rawTags().isEmpty()
                    ? skillTags : source.rawTags();
            ResumeItemEntity item = new ResumeItemEntity();
            item.userId = userId;
            item.resumeId = resumeId;
            item.category = category;
            item.title = title;
            item.content = content;
            item.metrics = source.metrics();
            item.skillTags = writeJson(skillTags);
            item.rawTags = writeJson(rawTags);
            item.version = 1;
            resumeMapper.insertItem(item);
        }
    }

    /** 解析版本快照 JSON；历史数据格式异常时返回空列表，不让详情页整体失败。 */
    private List<ResumeItemVO> parseSnapshotItems(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(snapshot);
            if (!root.isArray()) {
                return List.of();
            }
            List<ResumeItemVO> items = new ArrayList<>();
            for (JsonNode node : root) {
                items.add(new ResumeItemVO(
                        node.path("id").asText(""),
                        node.path("category").asText(""),
                        node.path("title").asText(""),
                        node.path("content").asText(""),
                        node.path("metrics").isNull() ? null : node.path("metrics").asText(""),
                        readStringList(node.get("skill_tags")),
                        readStringList(node.get("raw_tags")),
                        node.path("version").asInt(1),
                        null));
            }
            return items;
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private List<String> readStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item != null && !item.isNull()) {
                values.add(item.asText());
            }
        }
        return values;
    }

    /**
     * 切换版本：先把当前能力库同步回当前版本，再加载目标版本快照，并设为默认/匹配版本。
     * 这样选哪个版本，页面就展示哪个版本的内容，后续编辑也作用在这个版本上。
     */
    @Transactional
    public ResumeVersionVO switchVersion(long versionId) {
        long userId = RequestContext.requireUserId();
        ResumeVersionEntity target = resumeMapper.findActiveVersion(userId, versionId);
        if (target == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在或所属简历已删除");
        }
        if (resumeMapper.lockResume(userId, target.resumeId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        ResumeVersionEntity current = resumeMapper.findDefaultVersion(userId, target.resumeId);
        if (current != null) {
            // 切换前把当前编辑内容写回当前版本，避免在这个版本里的修改丢失。
            String json = writeJson(snapshotRows(resumeMapper.listItems(userId, target.resumeId)));
            resumeMapper.updateVersionSnapshot(userId, current.id, json);
        }
        if (current == null || !current.id.equals(target.id)) {
            resumeMapper.softDeleteItemsByResume(userId, target.resumeId);
            insertSnapshotItems(userId, target.resumeId, parseSnapshotItems(target.itemSnapshot));
            resumeMapper.clearDefault(userId, target.resumeId);
            if (resumeMapper.markVersionDefault(userId, target.resumeId, versionId) == 0) {
                throw new BizException(ErrorCode.NOT_FOUND);
            }
            // 切换版本时同步切换「当前简历」，否则能力和匹配仍会读另一份简历。
            resumeMapper.clearCurrentResume(userId);
            if (resumeMapper.markCurrentResume(userId, target.resumeId) == 0) {
                throw new BizException(ErrorCode.NOT_FOUND);
            }
            resumeMapper.touchResume(userId, target.resumeId);
        }
        return toVersionVO(resumeMapper.findVersion(userId, versionId));
    }

    /**
     * 原地覆盖指定版本的快照，不新增版本。
     *
     * <p>用于岗位定制时「覆盖当前版本」：版本 id、名称和创建时间保持不变；如果覆盖的是
     * 当前正在展示的版本，同时把能力库条目替换成新快照，保证页面看到的内容与版本一致。
     * 历史报告保存的是自己的快照，不受影响。</p>
     */
    @Transactional
    public ResumeVersionVO overwriteVersionSnapshot(long versionId, String snapshotJson) {
        long userId = RequestContext.requireUserId();
        ResumeVersionEntity target = resumeMapper.findActiveVersion(userId, versionId);
        if (target == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在或所属简历已删除");
        }
        if (resumeMapper.lockResume(userId, target.resumeId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        if (resumeMapper.updateVersionSnapshot(userId, versionId, snapshotJson) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在或已删除");
        }
        if (Boolean.TRUE.equals(target.isDefault)) {
            resumeMapper.softDeleteItemsByResume(userId, target.resumeId);
            insertSnapshotItems(userId, target.resumeId, parseSnapshotItems(snapshotJson));
        }
        resumeMapper.touchResume(userId, target.resumeId);
        return toVersionVO(resumeMapper.findVersion(userId, versionId));
    }

    /** 新建版本：复制当前能力库到一个新版本，并设为当前/匹配版本；最多 3 个。 */
    @Transactional
    public ResumeVersionVO createVersion() {
        long userId = RequestContext.requireUserId();
        ResumeEntity resume = ensureCurrentResume(userId);
        if (resumeMapper.lockResume(userId, resume.id) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        if (resumeMapper.countVersions(userId, resume.id) >= MAX_VERSIONS) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "每份简历最多 " + MAX_VERSIONS + " 个版本，请先删除一个历史版本");
        }
        List<ResumeItemEntity> items = resumeMapper.listItems(userId, resume.id);
        ResumeVersionEntity current = resumeMapper.findDefaultVersion(userId, resume.id);
        if (current != null) {
            resumeMapper.updateVersionSnapshot(userId, current.id, writeJson(snapshotRows(items)));
        }
        return toVersionVO(createSnapshotLocked(userId, resume.id, items));
    }

    /** 删除版本：归档，不影响历史报告；当前正在展示的版本必须先切走。 */
    @Transactional
    public ResumeDeleteResponse deleteVersion(long versionId) {
        long userId = RequestContext.requireUserId();
        ResumeVersionEntity version = resumeMapper.findVersion(userId, versionId);
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历版本不存在");
        }
        if (Boolean.TRUE.equals(version.isDefault)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "当前正在展示的版本不能删除，请先切换到其他版本");
        }
        if (resumeMapper.archiveVersion(userId, versionId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        resumeMapper.touchResume(userId, version.resumeId);
        return new ResumeDeleteResponse(true);
    }

    /**
     * 首份报告没有可用版本时，创建一份空快照版本，允许生成“基于有限信息”的报告。
     * 如果已有默认版本则直接返回。
     */
    @Transactional
    public ResumeVersionEntity ensureMatchVersion(long userId) {
        ResumeEntity resume = ensureCurrentResume(userId);
        ResumeVersionEntity defaultVersion = resumeMapper.findDefaultVersion(userId, resume.id);
        if (defaultVersion != null) {
            return defaultVersion;
        }
        List<ResumeVersionEntity> existing = resumeMapper.listVersions(userId, resume.id);
        if (!existing.isEmpty()) {
            ResumeVersionEntity latest = existing.get(0);
            resumeMapper.clearDefault(userId, resume.id);
            resumeMapper.markVersionDefault(userId, resume.id, latest.id);
            return resumeMapper.findVersion(userId, latest.id);
        }
        return createSnapshot(userId, resume.id);
    }

    private void lockUser(long userId) {
        if (userMapper.lockById(userId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在或已注销");
        }
    }

    private ResumeEntity requireResume(long userId, long id) {
        ResumeEntity resume = resumeMapper.findResume(userId, id);
        if (resume == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        return resume;
    }

    private String normalizeResumeName(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "简历名不能为空");
        }
        if (name.length() > MAX_RESUME_NAME_LENGTH) {
            throw new BizException(ErrorCode.INVALID_PARAM, "简历名最多 " + MAX_RESUME_NAME_LENGTH + " 字");
        }
        return name;
    }

    private List<ResumeSummaryVO> listResumeVOs(long userId) {
        return resumeMapper.listResumeSummaries(userId).stream()
                .map(row -> new ResumeSummaryVO(
                        Long.toString(row.id),
                        row.name,
                        Boolean.TRUE.equals(row.isCurrent),
                        row.itemCount == null ? 0 : row.itemCount,
                        row.defaultVersionId == null ? null : Long.toString(row.defaultVersionId),
                        row.defaultVersionName,
                        row.versionCount == null ? 0 : row.versionCount,
                        UserTime.toOffset(row.updatedAt)))
                .toList();
    }

    private ResumeSummaryVO toResumeVO(ResumeEntity resume, int itemCount) {
        if (resume == null) {
            return null;
        }
        ResumeVersionEntity defaultVersion = resumeMapper.findDefaultVersion(resume.userId, resume.id);
        int versionCount = resumeMapper.countVersions(resume.userId, resume.id);
        return new ResumeSummaryVO(
                Long.toString(resume.id),
                resume.name,
                Boolean.TRUE.equals(resume.isCurrent),
                itemCount,
                defaultVersion == null ? null : Long.toString(defaultVersion.id),
                defaultVersion == null ? null : defaultVersion.name,
                versionCount,
                UserTime.toOffset(resume.updatedAt));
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
     * 基于指定简历的当前条目生成新版本，并把新版本设为该简历的默认/当前版本。
     * 用于首次创建版本和用户手动「新建版本」。
     */
    private ResumeVersionEntity createSnapshot(long userId, long resumeId) {
        if (resumeMapper.lockResume(userId, resumeId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        return createSnapshotLocked(userId, resumeId, resumeMapper.listItems(userId, resumeId));
    }

    private ResumeVersionEntity createSnapshotLocked(long userId, long resumeId, List<ResumeItemEntity> items) {
        String json = writeJson(snapshotRows(items));
        String name = nextVersionName(userId, resumeId);
        resumeMapper.clearDefault(userId, resumeId);
        ResumeVersionEntity version = new ResumeVersionEntity();
        version.userId = userId;
        version.resumeId = resumeId;
        version.name = name;
        version.itemSnapshot = json;
        version.isDefault = true;
        resumeMapper.insertVersion(version);
        resumeMapper.touchResume(userId, resumeId);
        return version;
    }

    /**
     * 能力库发生增删改时，把当前条目写回当前版本快照（原地更新，不新增版本）。
     * 这样版本数始终不超过 3，切换版本也不会丢失编辑。
     */
    private ResumeVersionEntity syncActiveVersion(long userId, long resumeId) {
        if (resumeMapper.lockResume(userId, resumeId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "简历不存在或已删除");
        }
        List<ResumeItemEntity> items = resumeMapper.listItems(userId, resumeId);
        ResumeVersionEntity active = resumeMapper.findDefaultVersion(userId, resumeId);
        if (active == null) {
            return createSnapshotLocked(userId, resumeId, items);
        }
        String json = writeJson(snapshotRows(items));
        if (resumeMapper.updateVersionSnapshot(userId, active.id, json) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        resumeMapper.touchResume(userId, resumeId);
        return resumeMapper.findVersion(userId, active.id);
    }

    /** 版本名固定为 v1/v2/v3，删除一个后可以复用空出来的名字。 */
    private String nextVersionName(long userId, long resumeId) {
        // 包含已归档版本：历史数据可能仍保留 v1/v2/v3，不能只看 active 行
        Set<String> used = new LinkedHashSet<>(resumeMapper.listVersionNames(userId, resumeId));
        for (int i = 1; i <= MAX_VERSIONS; i++) {
            String candidate = "v" + i;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        throw new BizException(ErrorCode.INVALID_PARAM,
                "每份简历最多 " + MAX_VERSIONS + " 个版本，请先删除一个历史版本");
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
                UserTime.toOffset(item.updatedAt));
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
                UserTime.toOffset(item.updatedAt));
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
                UserTime.toOffset(version.createdAt));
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

}
