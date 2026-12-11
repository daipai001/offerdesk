package com.offerdesk.module.user.job.service;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.module.user.job.domain.dto.JobLinkImportRequest;
import com.offerdesk.module.user.job.service.impl.JobImportServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobImportServiceTest {

    @Mock
    private com.offerdesk.common.ai.AiVisionClient visionClient;
    @Mock
    private AiGate aiGate;
    @Mock
    private AiUsageService aiUsageService;
    @Mock
    private RateLimitService rateLimitService;

    private JobImportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new JobImportServiceImpl(visionClient, aiGate, aiUsageService, rateLimitService);
        RequestContext.setUserId(9L);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void importLinkRejectsBlankUrl() {
        assertThrows(BizException.class, () -> service.importLink(new JobLinkImportRequest(" ")));
    }

    @Test
    void importLinkRejectsLongUrl() {
        assertThrows(BizException.class,
                () -> service.importLink(new JobLinkImportRequest("https://example.com/" + "a".repeat(600))));
    }

    @Test
    void importLinkRejectsNonHttpScheme() {
        assertThrows(BizException.class,
                () -> service.importLink(new JobLinkImportRequest("ftp://example.com/jd")));
    }

    @Test
    void importLinkRejectsLocalhost() {
        assertThrows(BizException.class,
                () -> service.importLink(new JobLinkImportRequest("http://localhost:80/jd")));
    }

    @Test
    void importLinkRejectsPrivateIp() {
        assertThrows(BizException.class,
                () -> service.importLink(new JobLinkImportRequest("http://127.0.0.1/jd")));
    }

    @Test
    void importLinkRejectsNonStandardPort() {
        assertThrows(BizException.class,
                () -> service.importLink(new JobLinkImportRequest("http://example.com:8080/jd")));
    }

    @Test
    void importImageRejectsMissingFile() {
        assertThrows(BizException.class, () -> service.importImage(null));
    }

    @Test
    void importImageRejectsOversizedFile() {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(8L * 1024 * 1024 + 1);

        assertThrows(BizException.class, () -> service.importImage(file));
    }
}
