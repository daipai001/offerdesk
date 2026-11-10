package com.offerdesk.module.user.career.service.impl;

import com.offerdesk.module.user.career.service.CareerCatalogService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityLabelVO;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilitySet;
import com.offerdesk.module.user.career.domain.vo.CareerCapabilityStat;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionCapabilitiesVO;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionTreeVO;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionVO;
import com.offerdesk.module.user.career.domain.vo.CareerFamilyVO;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.offerdesk.module.user.career.service.CareerMarketQueryService;

/** 用户端职业方向目录与方向级常见能力。 */
@Service
public class CareerCatalogServiceImpl implements CareerCatalogService {

    private final CareerMarketMapper careerMarketMapper;
    private final CareerMarketQueryService careerMarketQueryService;

    public CareerCatalogServiceImpl(CareerMarketMapper careerMarketMapper,
            CareerMarketQueryService careerMarketQueryService) {
        this.careerMarketMapper = careerMarketMapper;
        this.careerMarketQueryService = careerMarketQueryService;
    }

    public CareerDirectionTreeVO tree() {
        List<CareerDirectionRow> rows = careerMarketMapper.listDirections();
        Map<String, CareerDirectionRow> families = new LinkedHashMap<>();
        for (CareerDirectionRow row : rows) {
            if (row.parentCode == null || row.parentCode.isBlank()) {
                families.put(row.code, row);
            }
        }
        Map<String, List<CareerDirectionVO>> children = new LinkedHashMap<>();
        for (CareerDirectionRow row : rows) {
            if (row.parentCode == null || !families.containsKey(row.parentCode)) {
                continue;
            }
            CareerDirectionRow family = families.get(row.parentCode);
            children.computeIfAbsent(row.parentCode, key -> new ArrayList<>())
                    .add(new CareerDirectionVO(row.code, row.name, row.description,
                            family.code, family.name));
        }
        List<CareerFamilyVO> result = new ArrayList<>(families.size());
        for (CareerDirectionRow family : families.values()) {
            result.add(new CareerFamilyVO(family.code, family.name, family.description,
                    List.copyOf(children.getOrDefault(family.code, List.of()))));
        }
        return new CareerDirectionTreeVO(List.copyOf(result));
    }

    /**
     * 方向或职业大类的常见能力。用户端只拿到名称和核心/重要/个别标签；
     * 样本不足时 mode=BASELINE，连基线都没有时返回空列表由前端提示「本次岗位参考」。
     */
    public CareerDirectionCapabilitiesVO capabilities(String code, Long clusterId) {
        CareerDirectionRow direction = careerMarketMapper.findDirection(code);
        if (direction == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        String familyCode;
        String directionCode;
        if (direction.parentCode == null || direction.parentCode.isBlank()) {
            familyCode = direction.code;
            directionCode = null;
        } else {
            familyCode = direction.parentCode;
            directionCode = direction.code;
        }

        CareerCapabilitySet set = careerMarketQueryService.resolve(clusterId, familyCode, directionCode);
        CareerDirectionRow family = careerMarketMapper.findDirection(set.familyCode());
        CareerDirectionRow resolvedDirection = set.directionCode() == null
                ? null : careerMarketMapper.findDirection(set.directionCode());
        List<CareerCapabilityLabelVO> labels = new ArrayList<>(set.capabilities().size());
        for (CareerCapabilityStat stat : set.capabilities()) {
            labels.add(new CareerCapabilityLabelVO(stat.code(), stat.name(), stat.tier(),
                    labelOf(stat.tier())));
        }
        String name = resolvedDirection != null ? resolvedDirection.name
                : (family != null ? family.name : direction.name);
        return new CareerDirectionCapabilitiesVO(
                set.directionCode(),
                name,
                set.familyCode(),
                family != null ? family.name : null,
                set.source(),
                !"OBSERVED".equals(set.source()),
                List.copyOf(labels));
    }

    private static String labelOf(String tier) {
        if ("CORE".equals(tier)) {
            return "核心";
        }
        if ("IMPORTANT".equals(tier)) {
            return "重要";
        }
        return "个别";
    }
}
