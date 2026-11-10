package com.offerdesk.module.user.notification.service;

import com.offerdesk.module.user.notification.config.WeChatSubscribeProperties;
import com.offerdesk.module.user.account.domain.entity.ConsentEntity;
import com.offerdesk.module.user.task.domain.entity.ReminderSettingsEntity;
import com.offerdesk.module.user.task.domain.entity.TaskEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.common.integration.wechat.WeChatAccessTokenProvider;
import com.offerdesk.module.user.account.mapper.ConsentMapper;
import com.offerdesk.module.user.task.mapper.ReminderMapper;
import com.offerdesk.module.user.task.mapper.TaskMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import com.offerdesk.common.settings.service.SystemSettingsService;

/**
 * 微信订阅消息发送器。
 * 只发送已到期、未推送、用户仍授权且有额度的待办；静默时段与每日上限在此生效。
 * 本地 mock 用户不调用真实微信接口，只走 dry-run 以便联调。
 */
@Service
public class WeChatSubscribeNotifier {

    private static final Logger log = LoggerFactory.getLogger(WeChatSubscribeNotifier.class);
    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String SEND_URL = "https://api.weixin.qq.com/cgi-bin/message/subscribe/send";
    private static final String DAILY_KEY_PREFIX = "notify:daily:";
    private static final int BATCH_SIZE = 50;

    private final TaskMapper taskMapper;
    private final UserMapper userMapper;
    private final ConsentMapper consentMapper;
    private final ReminderMapper reminderMapper;
    private final StringRedisTemplate redis;
    private final WeChatAccessTokenProvider tokenProvider;
    private final WeChatSubscribeProperties properties;
    private final SystemSettingsService systemSettingsService;
    private final boolean mockLogin;
    private final RestClient restClient;

    public WeChatSubscribeNotifier(TaskMapper taskMapper, UserMapper userMapper, ConsentMapper consentMapper,
            ReminderMapper reminderMapper, StringRedisTemplate redis, WeChatAccessTokenProvider tokenProvider,
            WeChatSubscribeProperties properties, SystemSettingsService systemSettingsService,
            @Value("${offerdesk.wechat.mock-login:false}") boolean mockLogin) {
        this.taskMapper = taskMapper;
        this.userMapper = userMapper;
        this.consentMapper = consentMapper;
        this.reminderMapper = reminderMapper;
        this.redis = redis;
        this.tokenProvider = tokenProvider;
        this.properties = properties;
        this.systemSettingsService = systemSettingsService;
        this.mockLogin = mockLogin;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(10_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 扫描一批到期待办并尝试推送。返回本次成功（含 dry-run）的条数。
     */
    public int dispatchDue() {
        // 管理端「微信推送」开关关闭时整轮跳过：站内待办继续生成，只是不发订阅消息
        if (!systemSettingsService.wechatPushEnabled()) {
            log.info("wechat push disabled by system settings, skip this round");
            return 0;
        }
        if (!properties.isEnabled()) {
            return 0;
        }
        String templateId = properties.getTemplateId();
        if (templateId == null || templateId.isBlank()) {
            log.debug("subscribe template id is empty, skip dispatch");
            return 0;
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<TaskEntity> tasks = taskMapper.listNotifyCandidates(now, BATCH_SIZE);
        Map<Long, ReminderSettingsEntity> settingsCache = new HashMap<>();
        int sent = 0;
        for (TaskEntity task : tasks) {
            ReminderSettingsEntity settings = settingsCache.computeIfAbsent(task.userId, this::loadSettings);
            if (!Boolean.TRUE.equals(settings.wechatEnabled) || inQuietHours(settings)
                    || dailyLimitReached(task.userId, settings)) {
                continue;
            }

            UserEntity user = userMapper.findById(task.userId);
            if (user == null || user.openid == null || user.openid.isBlank()) {
                continue;
            }
            ConsentEntity consent = consentMapper.find(task.userId, templateId);
            if (consent == null || !"GRANTED".equals(consent.status)
                    || consent.quota == null || consent.quota <= 0) {
                continue;
            }

            if (mockLogin || user.openid.startsWith("mock_")) {
                succeed(task, templateId, "dry-run mock user");
                sent++;
                continue;
            }

            if (sendWithRetry(user.openid, task, templateId, consent)) {
                sent++;
            }
        }
        if (sent > 0) {
            log.info("wechat subscribe messages sent: {}", sent);
        }
        return sent;
    }

    /** token 失效时刷新并重试一次；调用异常留给下一轮调度。 */
    private boolean sendWithRetry(String openid, TaskEntity task, String templateId, ConsentEntity consent) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                String token = tokenProvider.getToken();
                SendResponse response = restClient.post()
                        .uri(SEND_URL + "?access_token={token}", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(buildPayload(openid, task, templateId))
                        .retrieve()
                        .body(SendResponse.class);
                if (response == null) {
                    log.warn("subscribe send returned empty body, task={}", task.id);
                    return false;
                }
                if (response.errcode == null || response.errcode == 0) {
                    succeed(task, templateId, "sent");
                    return true;
                }
                if (response.errcode == 40001 || response.errcode == 42001) {
                    tokenProvider.invalidate();
                    continue;
                }
                if (response.errcode == 43101) {
                    log.info("user refused subscribe message, userId={}", task.userId);
                    consentMapper.markDenied(task.userId, templateId);
                    markNotified(task);
                    return false;
                }
                if (response.errcode == -1 || response.errcode == 45009 || response.errcode == 45011) {
                    log.warn("subscribe send retryable error {} {}, task={}",
                            response.errcode, response.errmsg, task.id);
                    return false;
                }
                log.warn("subscribe send failed {} {}, task={}", response.errcode, response.errmsg, task.id);
                markNotified(task);
                return false;
            } catch (RestClientException ex) {
                log.warn("subscribe send request failed, task={}: {}", task.id, ex.getMessage());
                return false;
            } catch (IllegalStateException ex) {
                log.warn("subscribe token unavailable: {}", ex.getMessage());
                return false;
            }
        }
        return false;
    }

    private Map<String, Object> buildPayload(String openid, TaskEntity task, String templateId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(properties.getTitleKey(), Map.of("value", truncate(title(task), 20)));
        data.put(properties.getTimeKey(), Map.of("value",
                task.planAt.atOffset(ZoneOffset.UTC).atZoneSameInstant(USER_ZONE).format(TIME_FORMAT)));
        data.put(properties.getRemarkKey(), Map.of("value", truncate(remark(task), 20)));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("touser", openid);
        payload.put("template_id", templateId);
        payload.put("page", properties.getPage());
        payload.put("miniprogram_state", properties.getMiniprogramState());
        payload.put("lang", "zh_CN");
        payload.put("data", data);
        return payload;
    }

    private String title(TaskEntity task) {
        String company = task.company == null || task.company.isBlank() ? "岗位" : task.company;
        return switch (task.taskType) {
            case "DEADLINE" -> "投递截止：" + company;
            case "SILENT_7D" -> "进度提醒：" + company;
            case "NO_RESPONSE" -> "无回应提醒：" + company;
            case "THANKS" -> "感谢信提醒：" + company;
            case "REVIEW" -> "复盘提醒：" + company;
            default -> "求职提醒：" + company;
        };
    }

    private String remark(TaskEntity task) {
        return task.title == null || task.title.isBlank() ? "点击查看并处理" : task.title;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private void succeed(TaskEntity task, String templateId, String reason) {
        markNotified(task);
        consentMapper.consumeQuota(task.userId, templateId);
        countDaily(task.userId);
        log.info("subscribe {} task={} userId={}", reason, task.id, task.userId);
    }

    private void markNotified(TaskEntity task) {
        taskMapper.markNotified(task.userId, task.id, LocalDateTime.now(ZoneOffset.UTC));
    }

    private boolean inQuietHours(ReminderSettingsEntity settings) {
        int start = settings.quietStart == null ? 22 : settings.quietStart;
        int end = settings.quietEnd == null ? 8 : settings.quietEnd;
        if (start == end) {
            return false;
        }
        int hour = LocalTime.now(USER_ZONE).getHour();
        return start > end ? (hour >= start || hour < end) : (hour >= start && hour < end);
    }

    private boolean dailyLimitReached(long userId, ReminderSettingsEntity settings) {
        int limit = settings.dailyLimit == null ? 2 : settings.dailyLimit;
        String value = redis.opsForValue().get(dailyKey(userId));
        return value != null && Integer.parseInt(value) >= limit;
    }

    private void countDaily(long userId) {
        String key = dailyKey(userId);
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, Duration.ofHours(48));
        }
    }

    private String dailyKey(long userId) {
        return DAILY_KEY_PREFIX + userId + ":" + LocalDate.now(USER_ZONE);
    }

    /** 没有设置行的用户按 PRD 默认值处理。 */
    private ReminderSettingsEntity loadSettings(long userId) {
        ReminderSettingsEntity settings = reminderMapper.findByUser(userId);
        if (settings != null) {
            return settings;
        }
        ReminderSettingsEntity defaults = new ReminderSettingsEntity();
        defaults.userId = userId;
        defaults.deadlineHours = 48;
        defaults.silentDays = 7;
        defaults.noResponseDays = 21;
        defaults.thanksHours = 2;
        defaults.reviewHour = 9;
        defaults.dailyLimit = 2;
        defaults.quietStart = 22;
        defaults.quietEnd = 8;
        defaults.wechatEnabled = true;
        return defaults;
    }

    record SendResponse(Integer errcode, String errmsg) {
    }
}
