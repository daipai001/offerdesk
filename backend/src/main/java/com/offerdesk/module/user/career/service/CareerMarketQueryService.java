package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.career.domain.entity.CareerCapabilityStatRow;
import com.offerdesk.module.user.career.domain.entity.CareerTitleClusterEntity;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilitySet;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityStat;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 公共岗位能力的读取与层级兜底。
 *
 * <p>取数顺序固定为：
 * 岗位标题簇 ≥ 10 → 方向 ≥ 10 → 职业大类 ≥ 10 → 职业大类人工基线 → 本次岗位参考。
 * 观察统计达到阈值后，人工基线只补充观察统计里缺失的能力，不覆盖真实频率。
 */
@Service
public class CareerMarketQueryService {

    public static final int MIN_OBSERVED_SAMPLES = 10;

    private final CareerMarketMapper careerMarketMapper;

    public CareerMarketQueryService(CareerMarketMapper careerMarketMapper) {
        this.careerMarketMapper = careerMarketMapper;
    }

    /**
     * 解析一组能力标签。clusterId 可以为空；传入时会自动带出职业大类/方向。
     * 若连基线都没有，返回 scope=JOB_REFERENCE 的空集合，由调用方使用本次岗位的 AI 抽取标签。
     */
    public CareerCapabilitySet resolve(Long clusterId, String familyCode, String directionCode) {
        CareerTitleClusterEntity cluster = null;
        if (clusterId != null) {
            cluster = careerMarketMapper.findClusterById(clusterId);
            if (cluster != null) {
                familyCode = cluster.familyCode;
                directionCode = cluster.directionCode;
            }
        }

        if (cluster != null && cluster.sampleCount != null
                && cluster.sampleCount >= MIN_OBSERVED_SAMPLES) {
            List<CareerCapabilityStat> observed = toObserved(
                    careerMarketMapper.listClusterCapabilities(cluster.id), "OBSERVED");
            if (!observed.isEmpty()) {
                return supplementWithBaseline("CLUSTER", familyCode, directionCode, cluster.id,
                        cluster.sampleCount, observed);
            }
        }

        if (directionCode != null) {
            int directionSamples = careerMarketMapper.countDirectionSamples(directionCode);
            if (directionSamples >= MIN_OBSERVED_SAMPLES) {
                List<CareerCapabilityStat> observed = toObserved(
                        careerMarketMapper.listDirectionCapabilities(directionCode), "OBSERVED");
                if (!observed.isEmpty()) {
                    return supplementWithBaseline("DIRECTION", familyCode, directionCode, null,
                            directionSamples, observed);
                }
            }
        }

        if (familyCode != null) {
            int familySamples = careerMarketMapper.countFamilySamples(familyCode);
            if (familySamples >= MIN_OBSERVED_SAMPLES) {
                List<CareerCapabilityStat> observed = toObserved(
                        careerMarketMapper.listFamilyCapabilities(familyCode), "OBSERVED");
                if (!observed.isEmpty()) {
                    return supplementWithBaseline("FAMILY", familyCode, directionCode, null,
                            familySamples, observed);
                }
            }
        }

        List<CareerCapabilityStat> baseline = baselineFor(familyCode, directionCode);
        int sampleCount = directionCode != null
                ? careerMarketMapper.countDirectionSamples(directionCode)
                : (familyCode != null ? careerMarketMapper.countFamilySamples(familyCode) : 0);
        if (!baseline.isEmpty()) {
            return new CareerCapabilitySet("BASELINE", familyCode, directionCode, null,
                    sampleCount, "BASELINE", baseline);
        }

        return new CareerCapabilitySet("JOB_REFERENCE", familyCode, directionCode, null,
                sampleCount, "NONE", List.of());
    }

    private CareerCapabilitySet supplementWithBaseline(String scope, String familyCode,
            String directionCode, Long clusterId, int sampleCount,
            List<CareerCapabilityStat> observed) {
        Set<String> existing = new HashSet<>();
        for (CareerCapabilityStat stat : observed) {
            existing.add(stat.code());
        }
        List<CareerCapabilityStat> merged = new ArrayList<>(observed);
        for (CareerCapabilityStat baseline : baselineFor(familyCode, directionCode)) {
            if (!existing.contains(baseline.code())) {
                merged.add(baseline);
            }
        }
        return new CareerCapabilitySet(scope, familyCode, directionCode, clusterId,
                sampleCount, "OBSERVED", List.copyOf(merged));
    }

    private List<CareerCapabilityStat> baselineFor(String familyCode, String directionCode) {
        List<CareerCapabilityStatRow> rows = List.of();
        if (directionCode != null) {
            rows = careerMarketMapper.listBaselineCapabilities(directionCode);
        }
        if (rows.isEmpty() && familyCode != null) {
            rows = careerMarketMapper.listBaselineCapabilities(familyCode);
        }
        List<CareerCapabilityStat> result = new ArrayList<>(rows.size());
        for (CareerCapabilityStatRow row : rows) {
            result.add(new CareerCapabilityStat(row.code, row.name, row.tier, "BASELINE",
                    null, null, null));
        }
        return result;
    }

    private List<CareerCapabilityStat> toObserved(List<CareerCapabilityStatRow> rows, String source) {
        List<CareerCapabilityStat> result = new ArrayList<>(rows.size());
        for (CareerCapabilityStatRow row : rows) {
            BigDecimal mustRatio = null;
            if (row.mustCount != null && row.sampleCount != null && row.sampleCount > 0) {
                mustRatio = BigDecimal.valueOf(row.mustCount)
                        .divide(BigDecimal.valueOf(row.sampleCount), 4, RoundingMode.HALF_UP);
            }
            result.add(new CareerCapabilityStat(row.code, row.name, row.tier, source,
                    row.sampleCount, row.frequency, mustRatio));
        }
        result.sort(Comparator
                .comparingInt((CareerCapabilityStat stat) -> tierOrder(stat.tier()))
                .thenComparing(stat -> stat.frequency() == null
                        ? BigDecimal.ZERO : stat.frequency(), Comparator.reverseOrder())
                .thenComparing(CareerCapabilityStat::name));
        return result;
    }

    private static int tierOrder(String tier) {
        if ("CORE".equals(tier)) {
            return 0;
        }
        if ("IMPORTANT".equals(tier)) {
            return 1;
        }
        return 2;
    }
}
