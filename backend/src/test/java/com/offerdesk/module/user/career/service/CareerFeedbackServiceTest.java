package com.offerdesk.module.user.career.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.career.domain.dto.CareerFeedbackRequest;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionFeedbackEntity;
import com.offerdesk.module.user.career.domain.entity.CareerDirectionRow;
import com.offerdesk.module.user.career.mapper.CareerFeedbackMapper;
import com.offerdesk.module.user.career.mapper.CareerMarketMapper;
import com.offerdesk.module.user.career.domain.vo.CareerFeedbackVO;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.offerdesk.module.user.career.service.impl.CareerFeedbackServiceImpl;

/** 方向反馈：只写私人表，方向必须存在且不能是大类。 */
@ExtendWith(MockitoExtension.class)
class CareerFeedbackServiceTest {

    @Mock
    private CareerFeedbackMapper careerFeedbackMapper;

    @Mock
    private CareerMarketMapper careerMarketMapper;

    private CareerFeedbackServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CareerFeedbackServiceImpl(careerFeedbackMapper, careerMarketMapper);
        RequestContext.setUserId(58L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void savesFeedbackForExistingDirection() {
        CareerDirectionRow direction = new CareerDirectionRow();
        direction.code = "BACKEND";
        direction.name = "后端开发";
        direction.parentCode = "TECH";
        when(careerMarketMapper.findDirection("BACKEND")).thenReturn(direction);

        CareerFeedbackVO result = service.save(new CareerFeedbackRequest(
                "backend", "INTERESTED", " 想试试 "));

        assertEquals("BACKEND", result.directionCode());
        assertEquals("INTERESTED", result.feedback());
        assertEquals("想试试", result.note());
        ArgumentCaptor<CareerDirectionFeedbackEntity> captor =
                ArgumentCaptor.forClass(CareerDirectionFeedbackEntity.class);
        verify(careerFeedbackMapper).upsert(captor.capture());
        assertEquals(58L, captor.getValue().userId);
        assertEquals("BACKEND", captor.getValue().directionCode);
    }

    @Test
    void rejectsFamilyCode() {
        CareerDirectionRow family = new CareerDirectionRow();
        family.code = "TECH";
        family.name = "技术研发";
        family.parentCode = null;
        when(careerMarketMapper.findDirection("TECH")).thenReturn(family);

        assertThrows(BizException.class,
                () -> service.save(new CareerFeedbackRequest("TECH", "INTERESTED", null)));
    }

    @Test
    void mapsFeedbackByDirection() {
        CareerDirectionFeedbackEntity entity = new CareerDirectionFeedbackEntity();
        entity.directionCode = "BACKEND";
        entity.feedback = "APPLIED";
        when(careerFeedbackMapper.listByUser(58L)).thenReturn(List.of(entity));

        assertEquals("APPLIED", service.feedbackByDirection(58L).get("BACKEND"));
    }
}
