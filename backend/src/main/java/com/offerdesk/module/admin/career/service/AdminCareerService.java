package com.offerdesk.module.admin.career.service;

import com.offerdesk.module.admin.career.domain.dto.CareerAliasMergeRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterSplitRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerClusterUpdateRequest;
import com.offerdesk.module.admin.career.domain.dto.CareerSampleUpdateRequest;
import com.offerdesk.module.admin.career.domain.vo.CareerAliasVO;
import com.offerdesk.module.admin.career.domain.vo.CareerCapabilityOptionVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterDetailVO;
import com.offerdesk.module.admin.career.domain.vo.CareerClusterPageVO;
import com.offerdesk.module.admin.career.domain.vo.CareerExtractionRebuildVO;
import com.offerdesk.module.admin.career.domain.vo.CareerRebuildVO;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionTreeVO;
import java.util.List;
import java.util.function.IntConsumer;

public interface AdminCareerService {

    CareerDirectionTreeVO directions();
    List<CareerCapabilityOptionVO> capabilities();
    CareerExtractionRebuildVO rebuildExtractions(String ip);
    CareerExtractionRebuildVO runExtractionRebuild(IntConsumer progress);
    CareerAliasVO mergeAlias(CareerAliasMergeRequest request, String ip);
    CareerClusterPageVO list(String q, String familyCode, String directionCode, Integer minSamples, Boolean unclassified, Integer limit, Integer offset);
    CareerClusterDetailVO detail(long id);
    CareerClusterDetailVO updateCluster(long id, CareerClusterUpdateRequest request, String ip);
    CareerClusterDetailVO updateSample(long id, CareerSampleUpdateRequest request, String ip);
    CareerClusterDetailVO mergeCluster(long sourceId, long targetId, String ip);
    CareerClusterDetailVO splitCluster(long sourceId, CareerClusterSplitRequest request, String ip);
    CareerRebuildVO rebuild(String ip);
}
