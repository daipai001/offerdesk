package com.offerdesk.module.admin.career.service.impl;

import com.offerdesk.module.admin.career.service.AdminCareerService;

import com.offerdesk.module.admin.career.domain.dto.CareerAliasMergeRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterSplitRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterUpdateRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerSampleUpdateRequest;
import com.offerdesk.module.admin.career.domain.entity.CareerClusterRow;
import com.offerdesk.module.admin.career.domain.entity.CareerSampleRow;
import com.offerdesk.module.admin.career.mapper.AdminCareerMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.module.admin.career.domain.vo.CareerAliasVO;
import com.offerdesk.module.admin.career.domain.vo.CareerCapabilityOptionVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterDetailVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterPageVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterVO;
import com.offerdesk.module.admin.career.domain.vo.CareerExtractionRebuildVO;
import com.offerdesk.module.admin.career.domain.vo.CareerRebuildVO;
import com.offerdesk.module.admin.career.domain.vo.CareerSampleVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.domain.entity.CareerTitleClusterEntity;
import com.offerdesk.module.user.capability.domain.entity.CapabilityEntity;
import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.service.CareerCatalogService;
import com.offerdesk.module.user.career.service.CareerMarketQueryService;
import com.offerdesk.module.user.career.service.CareerMarketService;
import com.offerdesk.module.user.job.service.JobCapabilityExtractionService;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionTreeVO;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.offerdesk.module.admin.audit.service.AdminAuditService;

import com.offerdesk.common.util.Strings;
import com.offerdesk.module.admin.auth.security.AdminPermissions;
/** 管理端公共岗位能力库维护。 */
@Service
public class AdminCareerServiceImpl implements AdminCareerService {

    private static final int MAX_LIST_SIZE = 100;

    private final CareerMarketService careerMarketService;
    private final CareerMarketQueryService careerMarketQueryService;
    private final CareerCatalogService careerCatalogService;
    private final CareerMarketMapper careerMarketMapper;
    private final AdminCareerMapper adminCareerMapper;
    private final JobCapabilityExtractionService jobCapabilityExtractionService;
    private final AdminAuditService adminAuditService;

    public AdminCareerServiceImpl(CareerMarketService careerMarketService,
            CareerMarketQueryService careerMarketQueryService,
            CareerCatalogService careerCatalogService,
            CareerMarketMapper careerMarketMapper,
            AdminCareerMapper adminCareerMapper,
            JobCapabilityExtractionService jobCapabilityExtractionService,
            AdminAuditService adminAuditService) {
        this.careerMarketService = careerMarketService;
        this.careerMarketQueryService = careerMarketQueryService;
        this.careerCatalogService = careerCatalogService;
        this.careerMarketMapper = careerMarketMapper;
        this.adminCareerMapper = adminCareerMapper;
        this.jobCapabilityExtractionService = jobCapabilityExtractionService;
        this.adminAuditService = adminAuditService;
    }

    /** 筛选器使用的职业大类 → 方向目录。 */
    public CareerDirectionTreeVO directions() {
        AdminContext.requirePermission(AdminPermissions.CAREER_READ);
        return careerCatalogService.tree();
    }

    /** 能力下拉选项。 */
    public List<CareerCapabilityOptionVO> capabilities() {
        AdminContext.requirePermission(AdminPermissions.CAREER_READ);
        return careerMarketMapper.listCapabilityCatalog().stream()
                .map(item -> new CareerCapabilityOptionVO(item.code, item.name))
                .toList();
    }

    /** 回填所有已解析岗位的私人能力抽取。 */
    public CareerExtractionRebuildVO rebuildExtractions(String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        CareerExtractionRebuildVO result = runExtractionRebuild(null);
        adminAuditService.log(null, "CAREER_EXTRACTION_REBUILD", "JOB_CAPABILITY", null, "SUCCESS",
                Map.of("scanned", result.scanned(), "succeeded", result.succeeded(),
                        "failed", result.failed()), ip);
        return result;
    }

    /** 供异步任务调用；权限由任务启动时校验，进度按已处理岗位数回调。 */
    public CareerExtractionRebuildVO runExtractionRebuild(IntConsumer progress) {
        List<JobEntity> jobs = adminCareerMapper.listParsedJobOwners();
        int succeeded = 0;
        int failed = 0;
        for (int index = 0; index < jobs.size(); index++) {
            JobEntity job = jobs.get(index);
            try {
                jobCapabilityExtractionService.extract(job.userId, job.id);
                succeeded++;
            } catch (RuntimeException ex) {
                failed++;
            }
            if (progress != null) {
                progress.accept(index + 1);
            }
        }
        return new CareerExtractionRebuildVO(jobs.size(), succeeded, failed);
    }

    /** 把别名映射到标准能力；已有同名别名会被重新指向目标能力。 */
    @Transactional
    public CareerAliasVO mergeAlias(CareerAliasMergeRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        if (request == null || request.alias() == null || request.alias().isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "别名不能为空");
        }
        String alias = request.alias().trim();
        String normalized = alias.toLowerCase(Locale.ROOT);
        CapabilityEntity target = careerMarketMapper.findCapability(
                request.targetCapabilityCode() == null ? ""
                        : request.targetCapabilityCode().trim().toLowerCase(Locale.ROOT));
        if (target == null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "目标能力不存在");
        }
        adminCareerMapper.upsertCapabilityAlias(target.id, alias, normalized);
        adminAuditService.log(null, "CAREER_ALIAS_MERGE", "CAPABILITY_ALIAS", target.id, "SUCCESS",
                Map.of("alias", alias, "target_capability", target.code), ip);
        return new CareerAliasVO(alias, normalized, target.code, target.name);
    }

    /** 岗位标题簇列表：标题、职业大类、方向、最小样本量筛选。 */
    public CareerClusterPageVO list(String q, String familyCode, String directionCode,
            Integer minSamples, Boolean unclassified, Integer limit, Integer offset) {
        AdminContext.requirePermission(AdminPermissions.CAREER_READ);
        int pageSize = limit == null || limit <= 0 ? 50 : Math.min(limit, MAX_LIST_SIZE);
        int pageOffset = offset == null || offset < 0 ? 0 : offset;
        List<CareerClusterVO> items = adminCareerMapper.list(Strings.blankToNull(q), Strings.blankToNull(familyCode),
                        Strings.blankToNull(directionCode), minSamples, unclassified, pageSize, pageOffset)
                .stream().map(AdminCareerServiceImpl::toVO).toList();
        long total = adminCareerMapper.count(Strings.blankToNull(q), Strings.blankToNull(familyCode),
                Strings.blankToNull(directionCode), minSamples, unclassified);
        return new CareerClusterPageVO(items, total);
    }

    /** 岗位标题簇详情：即使样本不足 10 个，也通过基线返回可用标签。 */
    public CareerClusterDetailVO detail(long id) {
        AdminContext.requirePermission(AdminPermissions.CAREER_READ);
        return detailInternal(id);
    }

    private CareerClusterDetailVO detailInternal(long id) {
        CareerClusterRow row = adminCareerMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        List<CareerSampleVO> samples = adminCareerMapper.listSamples(id).stream()
                .map(AdminCareerServiceImpl::toSampleVO).toList();
        return new CareerClusterDetailVO(toVO(row),
                careerMarketQueryService.resolve(row.id, row.familyCode, row.directionCode),
                samples);
    }

    /** 修正标题簇所属职业大类/方向，并同步该簇下所有去标识化样本。 */
    @Transactional
    public CareerClusterDetailVO updateCluster(long id, CareerClusterUpdateRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        CareerClusterRow row = adminCareerMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        String familyCode = request == null || request.familyCode() == null
                ? row.familyCode : request.familyCode().trim().toUpperCase(Locale.ROOT);
        String directionCode = request == null || request.directionCode() == null
                ? row.directionCode
                : (request.directionCode().isBlank() ? null
                        : request.directionCode().trim().toUpperCase(Locale.ROOT));
        if (familyCode == null || familyCode.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "缺少职业大类");
        }
        CareerDirectionRow family = careerMarketMapper.findDirection(familyCode);
        if (family == null || family.parentCode != null) {
            throw new BizException(ErrorCode.INVALID_PARAM, "职业大类不存在");
        }
        if (directionCode != null) {
            CareerDirectionRow direction = careerMarketMapper.findDirection(directionCode);
            if (direction == null || !familyCode.equals(direction.parentCode)) {
                throw new BizException(ErrorCode.INVALID_PARAM, "方向不属于该职业大类");
            }
        }
        adminCareerMapper.updateClusterClassification(id, familyCode, directionCode);
        adminCareerMapper.updateSamplesClassification(id, familyCode, directionCode);
        careerMarketService.refreshClusterStats(id);
        adminAuditService.log(null, "CAREER_CLUSTER_UPDATE", "JOB_CLUSTER", id, "SUCCESS",
                Map.of("from_family", row.familyCode,
                        "from_direction", row.directionCode == null ? "" : row.directionCode,
                        "to_family", familyCode,
                        "to_direction", directionCode == null ? "" : directionCode),
                ip);
        return detailInternal(id);
    }

    /** 排除 / 恢复异常公共样本，并重算该标题簇统计。 */
    @Transactional
    public CareerClusterDetailVO updateSample(long id, CareerSampleUpdateRequest request, String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        CareerSampleRow sample = adminCareerMapper.findSampleById(id);
        if (sample == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        String status = request == null || request.status() == null
                ? "" : request.status().trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(status) && !"EXCLUDED".equals(status)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "样本状态不合法");
        }
        adminCareerMapper.updateSampleStatus(id, status);
        if (sample.clusterId != null) {
            careerMarketService.refreshClusterStats(sample.clusterId);
        }
        adminAuditService.log(null, "CAREER_SAMPLE_STATUS", "JOB_SAMPLE", id, "SUCCESS",
                Map.of("cluster_id", sample.clusterId == null ? 0 : sample.clusterId,
                        "status", status),
                ip);
        return detailInternal(sample.clusterId);
    }

    /** 把来源标题簇的样本并入目标标题簇，然后删除空的来源簇。 */
    @Transactional
    public CareerClusterDetailVO mergeCluster(long sourceId, long targetId, String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        if (sourceId == targetId) {
            throw new BizException(ErrorCode.INVALID_PARAM, "不能合并到自身");
        }
        CareerClusterRow source = adminCareerMapper.findById(sourceId);
        CareerClusterRow target = adminCareerMapper.findById(targetId);
        if (source == null || target == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        adminCareerMapper.moveSamples(sourceId, targetId, target.familyCode, target.directionCode);
        adminCareerMapper.deleteCluster(sourceId);
        careerMarketService.refreshClusterStats(targetId);
        adminAuditService.log(null, "CAREER_CLUSTER_MERGE", "JOB_CLUSTER", sourceId, "SUCCESS",
                Map.of("target_id", targetId,
                        "source_title", source.canonicalTitle,
                        "target_title", target.canonicalTitle),
                ip);
        return detailInternal(targetId);
    }

    /**
     * 拆分标题簇：把选中的样本移到一个新标题簇。
     * 如果新标题归一后已存在，则直接并入已有标题簇。
     */
    @Transactional
    public CareerClusterDetailVO splitCluster(long sourceId, CareerClusterSplitRequest request,
            String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        CareerClusterRow source = adminCareerMapper.findById(sourceId);
        if (source == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (request == null || request.newTitle() == null || request.newTitle().isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请填写新标题");
        }
        if (request.sampleIds() == null || request.sampleIds().isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "至少选择一个样本");
        }
        Set<Long> sampleIds = new HashSet<>();
        for (String value : request.sampleIds()) {
            try {
                sampleIds.add(Long.parseLong(value));
            } catch (NumberFormatException ex) {
                throw new BizException(ErrorCode.INVALID_PARAM, "样本 ID 不合法");
            }
        }
        List<CareerSampleRow> samples = adminCareerMapper.listSamples(sourceId);
        Set<Long> existingIds = new HashSet<>();
        for (CareerSampleRow sample : samples) {
            existingIds.add(sample.id);
        }
        if (!existingIds.containsAll(sampleIds)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "样本不属于当前标题簇");
        }

        String title = request.newTitle().trim();
        String normalized = CareerMarketService.normalizeTitle(title);
        if (normalized.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "新标题无法归一");
        }
        String key = truncate(source.familyCode + "|"
                + (source.directionCode == null ? "" : source.directionCode) + "|" + normalized, 320);
        CareerTitleClusterEntity target = careerMarketMapper.findCluster(key);
        if (target != null && target.id != null && target.id == sourceId) {
            throw new BizException(ErrorCode.INVALID_PARAM, "新标题与原标题簇相同");
        }
        if (target == null) {
            CareerTitleClusterEntity created = new CareerTitleClusterEntity();
            created.familyCode = source.familyCode;
            created.directionCode = source.directionCode;
            created.clusterKey = key;
            created.canonicalTitle = truncate(title, 200);
            created.sampleCount = 0;
            created.confidence = BigDecimal.ZERO;
            created.status = "ACTIVE";
            try {
                careerMarketMapper.insertCluster(created);
                target = created;
            } catch (DuplicateKeyException ex) {
                target = careerMarketMapper.findCluster(key);
                if (target == null) {
                    throw ex;
                }
            }
        }

        int moved = adminCareerMapper.moveSelectedSamples(sourceId, target.id,
                new ArrayList<>(sampleIds), source.familyCode, source.directionCode);
        if (moved == 0) {
            throw new BizException(ErrorCode.INVALID_PARAM, "没有可拆分的样本");
        }
        careerMarketService.refreshClusterStats(sourceId);
        if (careerMarketMapper.countActiveSamples(sourceId) == 0) {
            adminCareerMapper.deleteCluster(sourceId);
        }
        careerMarketService.refreshClusterStats(target.id);
        adminAuditService.log(null, "CAREER_CLUSTER_SPLIT", "JOB_CLUSTER", sourceId, "SUCCESS",
                Map.of("target_id", target.id,
                        "moved", moved,
                        "new_title", title),
                ip);
        return detailInternal(target.id);
    }

    /**
     * 回填所有已解析岗位。可重复执行：去重键保证同一岗位不会重复计数，
     * 已有样本会更新标题、公司、方向和能力项。
     */
    public CareerRebuildVO rebuild(String ip) {
        AdminContext.requirePermission(AdminPermissions.CAREER_MANAGE);
        CareerMarketService.RebuildResult result = careerMarketService.rebuildAll();
        adminAuditService.log(null, "CAREER_REBUILD", "CAREER_MARKET", null, "SUCCESS",
                Map.of("scanned", result.scanned(),
                        "ingested", result.ingested(),
                        "skipped", result.skipped(),
                        "failed", result.failed(),
                        "clusters", result.clusters(),
                        "samples", result.activeSamples()),
                ip);
        return new CareerRebuildVO(result.scanned(), result.ingested(), result.skipped(),
                result.failed(), result.clusters(), result.activeSamples());
    }

    private static CareerClusterVO toVO(CareerClusterRow row) {
        return new CareerClusterVO(
                row.id == null ? null : Long.toString(row.id),
                row.familyCode,
                row.familyName,
                row.directionCode,
                row.directionName,
                row.canonicalTitle,
                row.sampleCount == null ? 0 : row.sampleCount,
                row.confidence,
                row.status,
                row.lastSeenAt,
                row.coreCount == null ? 0 : row.coreCount,
                row.importantCount == null ? 0 : row.importantCount);
    }

    private static CareerSampleVO toSampleVO(CareerSampleRow row) {
        return new CareerSampleVO(
                row.id == null ? null : Long.toString(row.id),
                row.normalizedTitle,
                row.company,
                row.city,
                row.salaryRange,
                row.seniority,
                row.status,
                row.lastSeenAt);
    }

private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
