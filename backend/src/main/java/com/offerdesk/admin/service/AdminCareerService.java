package com.offerdesk.admin.service;

import com.offerdesk.admin.entity.CareerClusterRow;
import com.offerdesk.admin.mapper.AdminCareerMapper;
import com.offerdesk.admin.security.AdminContext;
import com.offerdesk.admin.vo.CareerClusterDetailVO;
import com.offerdesk.admin.vo.CareerClusterPageVO;
import com.offerdesk.admin.vo.CareerClusterVO;
import com.offerdesk.admin.vo.CareerRebuildVO;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.user.service.CareerCatalogService;
import com.offerdesk.user.service.CareerMarketQueryService;
import com.offerdesk.user.service.CareerMarketService;
import com.offerdesk.user.vo.CareerDirectionTreeVO;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 管理端公共岗位能力库维护。 */
@Service
public class AdminCareerService {

    private static final int MAX_LIST_SIZE = 100;

    private final CareerMarketService careerMarketService;
    private final CareerMarketQueryService careerMarketQueryService;
    private final CareerCatalogService careerCatalogService;
    private final AdminCareerMapper adminCareerMapper;
    private final AdminAuditService adminAuditService;

    public AdminCareerService(CareerMarketService careerMarketService,
            CareerMarketQueryService careerMarketQueryService,
            CareerCatalogService careerCatalogService,
            AdminCareerMapper adminCareerMapper,
            AdminAuditService adminAuditService) {
        this.careerMarketService = careerMarketService;
        this.careerMarketQueryService = careerMarketQueryService;
        this.careerCatalogService = careerCatalogService;
        this.adminCareerMapper = adminCareerMapper;
        this.adminAuditService = adminAuditService;
    }

    /** 筛选器使用的职业大类 → 方向目录。 */
    public CareerDirectionTreeVO directions() {
        AdminContext.requirePermission("career.read");
        return careerCatalogService.tree();
    }

    /** 岗位标题簇列表：标题、职业大类、方向、最小样本量筛选。 */
    public CareerClusterPageVO list(String q, String familyCode, String directionCode,
            Integer minSamples, Integer limit) {
        AdminContext.requirePermission("career.read");
        int pageSize = limit == null || limit <= 0 ? 50 : Math.min(limit, MAX_LIST_SIZE);
        List<CareerClusterVO> items = adminCareerMapper.list(blankToNull(q), blankToNull(familyCode),
                        blankToNull(directionCode), minSamples, pageSize)
                .stream().map(AdminCareerService::toVO).toList();
        long total = adminCareerMapper.count(blankToNull(q), blankToNull(familyCode),
                blankToNull(directionCode), minSamples);
        return new CareerClusterPageVO(items, total);
    }

    /** 岗位标题簇详情：即使样本不足 10 个，也通过基线返回可用标签。 */
    public CareerClusterDetailVO detail(long id) {
        AdminContext.requirePermission("career.read");
        CareerClusterRow row = adminCareerMapper.findById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return new CareerClusterDetailVO(toVO(row),
                careerMarketQueryService.resolve(row.id, row.familyCode, row.directionCode));
    }

    /**
     * 回填所有已解析岗位。可重复执行：去重键保证同一岗位不会重复计数，
     * 已有样本会更新标题、公司、方向和能力项。
     */
    public CareerRebuildVO rebuild(String ip) {
        AdminContext.requirePermission("career.manage");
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

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
