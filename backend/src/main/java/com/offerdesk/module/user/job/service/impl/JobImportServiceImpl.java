package com.offerdesk.module.user.job.service.impl;

import com.offerdesk.module.user.job.service.JobImportService;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.ai.service.AiGate;
import com.offerdesk.common.ai.AiUnavailableException;
import com.offerdesk.module.user.ai.service.AiUsageService;
import com.offerdesk.common.ai.AiVisionClient;
import com.offerdesk.module.user.job.domain.dto.JobLinkImportRequest;
import com.offerdesk.module.user.job.domain.vo.JobTextImportResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 链接/截图导入 JD：只负责把外部内容变成可编辑文本，不直接创建岗位。
 *
 * <p>链接抓取有 SSRF 防护，只允许公网 http/https 的 80/443 端口；截图 OCR 走独立的
 * 视觉模型配置，DeepSeek 文本模型不支持图片。用户确认文本后才由 /jobs 保存。</p>
 */
@Service
public class JobImportServiceImpl implements JobImportService {

    private static final Logger log = LoggerFactory.getLogger(JobImportService.class);
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_TEXT_LENGTH = 20000;
    private static final int MAX_REDIRECTS = 3;
    private static final List<String> IMAGE_TYPES = List.of(
            "image/png", "image/jpeg", "image/webp");

    private final AiVisionClient visionClient;
    private final AiGate aiGate;
    private final AiUsageService aiUsageService;
    private final RateLimitService rateLimitService;
    private final HttpClient httpClient;

    public JobImportServiceImpl(AiVisionClient visionClient, AiGate aiGate,
            AiUsageService aiUsageService, RateLimitService rateLimitService) {
        this.visionClient = visionClient;
        this.aiGate = aiGate;
        this.aiUsageService = aiUsageService;
        this.rateLimitService = rateLimitService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** 抓取公网岗位页正文，返回可编辑文本。 */
    public JobTextImportResponse importLink(JobLinkImportRequest request) {
        rateLimitService.checkUser("job-link-import", RequestContext.requireUserId(), 20, Duration.ofHours(1));
        URI uri = parseUri(request.url());
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            validatePublicUri(uri);
            HttpResponse<InputStream> response;
            try {
                HttpRequest httpRequest = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", "Mozilla/5.0 (compatible; OfferDeskBot/1.0)")
                        .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.5")
                        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
                        .GET()
                        .build();
                response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCode.INTERNAL_ERROR, "链接读取被中断");
            } catch (Exception ex) {
                log.warn("job link fetch failed, url={}", uri, ex);
                throw new BizException(ErrorCode.INVALID_PARAM, "链接读取失败：" + ex.getMessage());
            }

            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("location").orElse("");
                closeQuietly(response.body());
                if (location.isBlank() || hop == MAX_REDIRECTS) {
                    throw new BizException(ErrorCode.INVALID_PARAM, "链接跳转过多或缺少跳转地址");
                }
                uri = uri.resolve(location.trim());
                continue;
            }
            if (status < 200 || status >= 300) {
                closeQuietly(response.body());
                throw new BizException(ErrorCode.INVALID_PARAM, "链接返回 HTTP " + status);
            }
            String contentType = response.headers().firstValue("content-type").orElse("");
            if (!contentType.isBlank() && !contentType.toLowerCase(Locale.ROOT).contains("html")
                    && !contentType.toLowerCase(Locale.ROOT).contains("text/plain")) {
                closeQuietly(response.body());
                throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED,
                        "该链接不是网页正文，无法导入");
            }
            byte[] body = readLimited(response.body(), MAX_BODY_BYTES, "页面内容过大");
            return parseHtml(uri, body);
        }
        throw new BizException(ErrorCode.INVALID_PARAM, "链接跳转过多");
    }

    /** 截图 OCR：走视觉模型，返回可编辑文本。 */
    public JobTextImportResponse importImage(MultipartFile file) {
        long userId = RequestContext.requireUserId();
        rateLimitService.checkUserStrict("job-image-import", userId, 10, Duration.ofHours(1));
        aiGate.requireVision(userId);
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "请选择一张招聘截图");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE, "截图不能超过 8MB");
        }
        String mime = detectImageType(file);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "截图读取失败");
        }
        if (!matchesMagic(bytes, mime)) {
            throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED, "截图格式与文件内容不一致");
        }
        long startedAt = System.nanoTime();
        String raw;
        try {
            AiVisionClient.VisionResult result = visionClient.extractText(bytes, mime);
            aiUsageService.record(userId, "JOB_OCR", 0, visionClient.model(),
                    result.tokensIn(), result.tokensOut(), result.latencyMs(), true, null);
            raw = result.text();
        } catch (Exception ex) {
            long latencyMs = (System.nanoTime() - startedAt) / 1_000_000;
            aiUsageService.recordFailure(userId, "JOB_OCR", 0, visionClient.model(),
                    latencyMs, ex.getClass().getSimpleName());
            if (ex instanceof AiUnavailableException aiEx) {
                throw aiEx;
            }
            throw new AiUnavailableException("视觉 OCR 调用失败：" + ex.getMessage());
        }
        String text = cleanModelText(raw);
        if (text.length() < 20) {
            throw new BizException(ErrorCode.PARSE_FAILED, "没有识别到有效招聘文字，请换一张更清晰的截图");
        }
        String normalized = truncate(normalize(text), MAX_TEXT_LENGTH);
        return new JobTextImportResponse("SCREENSHOT", null, null, normalized,
                normalized.length(), visionClient.model());
    }

    private URI parseUri(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.length() > 512) {
            throw new BizException(ErrorCode.INVALID_PARAM, "链接格式不正确");
        }
        try {
            return URI.create(value);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "链接格式不正确");
        }
    }

    /**
     * SSRF 防护：只允许公网 http/https 和标准端口。
     * 说明：校验后再连接存在 DNS 重绑定理论风险，当前通过端口限制和域名解析校验降低风险。
     */
    private void validatePublicUri(URI uri) {
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "只支持 http/https 链接");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "链接缺少域名");
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443) {
            throw new BizException(ErrorCode.INVALID_PARAM, "只支持 80/443 端口的公网链接");
        }
        String lower = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(lower) || lower.endsWith(".local") || lower.endsWith(".internal")) {
            throw new BizException(ErrorCode.INVALID_PARAM, "只支持公网链接");
        }
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (!isPublicAddress(address)) {
                    throw new BizException(ErrorCode.INVALID_PARAM, "只支持公网链接");
                }
            }
        } catch (UnknownHostException ex) {
            throw new BizException(ErrorCode.INVALID_PARAM, "域名无法解析");
        }
    }

    private boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            if (first == 0 || first == 10
                    || (first == 172 && second >= 16 && second <= 31)
                    || (first == 192 && second == 168)
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 169 && second == 254)) {
                return false;
            }
        } else if (bytes.length == 16) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            if ((first & 0xfe) == 0xfc) {
                return false;
            }
            if (first == 0xfe && (second & 0xc0) == 0x80) {
                return false;
            }
        }
        return true;
    }

    private JobTextImportResponse parseHtml(URI uri, byte[] bytes) {
        Document document;
        try {
            document = Jsoup.parse(new ByteArrayInputStream(bytes), null, uri.toString());
        } catch (Exception ex) {
            throw new BizException(ErrorCode.PARSE_FAILED, "网页内容解析失败");
        }
        document.select("script,style,noscript,nav,footer,header,aside,form,svg,iframe").remove();
        String title = document.title();
        Element root = document.selectFirst("article, main, [role=main]");
        if (root == null) {
            root = document.body();
        }
        String text = root == null ? "" : normalize(root.wholeText());
        if (text.length() < 30 && document.body() != null) {
            text = normalize(document.body().wholeText());
        }
        if (text.length() < 30) {
            throw new BizException(ErrorCode.PARSE_FAILED, "没有从链接中提取到有效正文");
        }
        String truncated = truncate(text, MAX_TEXT_LENGTH);
        return new JobTextImportResponse("LINK", uri.toString(),
                title == null || title.isBlank() ? null : truncate(title.trim(), 200),
                truncated, truncated.length(), null);
    }

    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        String replaced = text.replace('\u00a0', ' ').replace("\u200b", "")
                .replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder builder = new StringBuilder();
        String last = null;
        for (String rawLine : replaced.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.equals(last)) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line);
            last = line;
        }
        return builder.toString();
    }

    private String cleanModelText(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.startsWith("```")) {
            int firstLine = text.indexOf('\n');
            if (firstLine >= 0) {
                text = text.substring(firstLine + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
        }
        return text.trim();
    }

    private String detectImageType(MultipartFile file) {
        String contentType = file.getContentType();
        if (contentType != null && IMAGE_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            return contentType.toLowerCase(Locale.ROOT);
        }
        String name = file.getOriginalFilename() == null ? ""
                : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (name.endsWith(".webp")) {
            return "image/webp";
        }
        throw new BizException(ErrorCode.FILE_TYPE_UNSUPPORTED, "只支持 PNG/JPG/WEBP 截图");
    }

    private boolean matchesMagic(byte[] bytes, String mime) {
        if ("image/png".equals(mime)) {
            return bytes.length > 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P'
                    && bytes[2] == 'N' && bytes[3] == 'G';
        }
        if ("image/jpeg".equals(mime)) {
            return bytes.length > 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8;
        }
        if ("image/webp".equals(mime)) {
            return bytes.length > 12 && bytes[0] == 'R' && bytes[1] == 'I'
                    && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        }
        return false;
    }

    private byte[] readLimited(InputStream input, int maxBytes, String message) {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = stream.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new BizException(ErrorCode.FILE_TOO_LARGE, message);
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.PARSE_FAILED, "页面读取失败");
        }
    }

    private void closeQuietly(InputStream input) {
        if (input == null) {
            return;
        }
        try {
            input.close();
        } catch (Exception ignored) {
            // 忽略关闭异常，避免掩盖主流程错误。
        }
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
